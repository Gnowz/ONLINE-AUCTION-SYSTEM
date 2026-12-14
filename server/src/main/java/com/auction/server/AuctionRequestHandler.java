package com.auction.server;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.service.BidService;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.enums.ItemType;
import com.auction.common.enums.UserRole;
import com.auction.common.exception.AuctionException;
import com.auction.common.exception.DuplicateResourceException;
import com.auction.common.exception.PermissionDeniedException;
import com.auction.common.exception.ResourceNotFoundException;
import com.auction.common.model.Art;
import com.auction.common.model.Auction;
import com.auction.common.model.Bid;
import com.auction.common.model.Electronics;
import com.auction.common.model.Item;
import com.auction.common.model.Seller;
import com.auction.common.model.User;
import com.auction.common.model.Vehicle;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.auction.product.service.ProductService;
import com.auction.server.network.ClientHandler;
import com.auction.server.network.RequestHandler;
import com.auction.user.repository.UserRepository;
import com.auction.user.service.PasswordHasher;
import com.auction.user.service.UserManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

public class AuctionRequestHandler implements RequestHandler {
    private final ProductService productService;
    private final UserManager userManager;
    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final AuctionRepository auctionRepository;
    private final BidService bidService;
    private final Clock clock;
    private final Map<ClientHandler, User> sessions =
            Collections.synchronizedMap(new WeakHashMap<>());

    public AuctionRequestHandler(ProductService productService, UserManager userManager,
                                  UserRepository userRepository, PasswordHasher passwordHasher,
                                  AuctionRepository auctionRepository, BidService bidService) {
        this(productService, userManager, userRepository, passwordHasher, auctionRepository,
                bidService, Clock.systemUTC());
    }

    AuctionRequestHandler(ProductService productService, UserManager userManager,
                          UserRepository userRepository, PasswordHasher passwordHasher,
                          AuctionRepository auctionRepository, BidService bidService, Clock clock) {
        this.productService = Objects.requireNonNull(productService);
        this.userManager = Objects.requireNonNull(userManager);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.passwordHasher = Objects.requireNonNull(passwordHasher);
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
        this.bidService = Objects.requireNonNull(bidService);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public Response handleRequest(Request request, ClientHandler clientHandler) {
        if (request == null || request.getCommand() == null || request.getCommand().isBlank()) {
            return Response.failure(request == null ? null : request.getRequestId(),
                    "Request is missing a command.");
        }

        try {
            String command = request.getCommand().toUpperCase(Locale.ROOT);
            JsonObject data = request.getData();
            return switch (command) {
                case "REGISTER" -> register(request, data);
                case "LOGIN" -> login(request, data, clientHandler);
                case "LOGOUT" -> logout(request, clientHandler);
                case "GET_AUCTIONS" -> getAuctions(request);
                case "GET_PRODUCTS" -> getProducts(request);
                case "GET_PRODUCT" -> getProduct(request, data);
                case "CREATE_PRODUCT" -> createProduct(request, data, clientHandler);
                case "UPDATE_PRODUCT" -> updateProduct(request, data, clientHandler);
                case "DELETE_PRODUCT" -> deleteProduct(request, data, clientHandler);
                case "CREATE_AUCTION" -> createAuction(request, data, clientHandler);
                case "PLACE_BID" -> placeBid(request, data, clientHandler);
                default -> Response.failure(request.getRequestId(), "Unknown command: " + command);
            };
        } catch (AuctionException | IllegalArgumentException exception) {
            return Response.failure(request.getRequestId(), exception.getMessage());
        }
    }

    private Response register(Request request, JsonObject data) {
        String username = requiredString(data, "username");
        String password = requiredString(data, "password");
        String email = requiredString(data, "email");
        UserRole role = parseRole(requiredString(data, "role"));
        String shopName = optionalString(data, "shopName");

        synchronized (userManager) {
            boolean duplicate = userRepository.findAll().stream()
                    .anyMatch(user -> user.getUsername().equalsIgnoreCase(username));
            if (duplicate) {
                throw new DuplicateResourceException("Username is already registered.");
            }

            boolean registered;
            if (role == UserRole.SELLER) {
                registered = userManager.registerSeller(username, password, email, shopName);
            } else if (role == UserRole.BIDDER) {
                registered = userManager.registerBidder(username, password, email);
            } else {
                return Response.failure(request.getRequestId(), "Only bidders and sellers can register.");
            }
            if (!registered) {
                return Response.failure(request.getRequestId(), "Registration details are invalid.");
            }

            User user = userManager.findUserByUsername(username);
            if (user == null) {
                throw new IllegalStateException("Registered user could not be loaded.");
            }
            userRepository.save(user);
            return Response.success(request.getRequestId(), "Registration successful.",
                    userJson(user));
        }
    }

    private Response login(Request request, JsonObject data, ClientHandler clientHandler) {
        requireClient(clientHandler);
        String username = requiredString(data, "username");
        String password = requiredString(data, "password");
        User user = null;

        synchronized (userManager) {
            if (userManager.login(username, password)) {
                user = userManager.getCurrentUser();
                userManager.logout();
            }
        }

        if (user == null) {
            user = userRepository.findAll().stream()
                    .filter(candidate -> candidate.getUsername().equalsIgnoreCase(username))
                    .filter(candidate -> passwordHasher.verifyPassword(
                            password, candidate.getPasswordHash()))
                    .findFirst()
                    .orElse(null);
        }
        if (user == null) {
            return Response.failure(request.getRequestId(), "Username or password is incorrect.");
        }

        sessions.put(clientHandler, user);
        return Response.success(request.getRequestId(), "Login successful.", userJson(user));
    }

    private Response logout(Request request, ClientHandler clientHandler) {
        requireClient(clientHandler);
        sessions.remove(clientHandler);
        return Response.success(request.getRequestId(), "Logout successful.", new JsonObject());
    }

    private Response getAuctions(Request request) {
        refreshAuctionStatuses();
        JsonArray auctions = new JsonArray();
        auctionRepository.findAll().forEach(auction -> auctions.add(auctionJson(auction)));
        JsonObject data = new JsonObject();
        data.add("auctions", auctions);
        return Response.success(request.getRequestId(), "Auctions loaded.", data);
    }

    private Response getProducts(Request request) {
        JsonArray products = new JsonArray();
        productService.getAllProducts().forEach(item -> products.add(itemJson(item)));
        JsonObject data = new JsonObject();
        data.add("products", products);
        return Response.success(request.getRequestId(), "Products loaded.", data);
    }

    private Response getProduct(Request request, JsonObject data) {
        Item item = productService.getProductById(requiredString(data, "itemId"));
        return Response.success(request.getRequestId(), "Product loaded.", itemJson(item));
    }

    private Response createProduct(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        Item item = productService.createProduct(user.getId(), buildItem(user.getId(), data));
        return Response.success(request.getRequestId(), "Product created.", itemJson(item));
    }

    private Response updateProduct(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        Item item = productService.updateProduct(user.getId(), requiredString(data, "itemId"),
                requiredString(data, "name"), requiredString(data, "description"),
                requiredDecimal(data, "startingPrice"));
        return Response.success(request.getRequestId(), "Product updated.", itemJson(item));
    }

    private Response deleteProduct(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        productService.deleteProduct(user.getId(), requiredString(data, "itemId"));
        return Response.success(request.getRequestId(), "Product deleted.", new JsonObject());
    }

    private Response createAuction(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        String itemId = requiredString(data, "itemId");
        Item item = productService.getProductById(itemId);
        if (!item.getSellerId().equals(user.getId())) {
            throw new PermissionDeniedException("A seller can only auction their own products.");
        }
        if (auctionRepository.findAll().stream()
                .anyMatch(auction -> itemId.equals(auction.getItemId()))) {
            throw new DuplicateResourceException("This product already belongs to an auction.");
        }

        Instant startTime = requiredInstant(data, "startTime");
        Instant endTime = requiredInstant(data, "endTime");
        Instant now = clock.instant();
        if (startTime.isBefore(now) || !endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("Auction times must be valid and in the future.");
        }
        BigDecimal minBidStep = optionalDecimal(data, "minBidStep", BigDecimal.ZERO);
        if (minBidStep.signum() < 0) {
            throw new IllegalArgumentException("Minimum bid step cannot be negative.");
        }

        Auction auction = new Auction(itemId, user.getId(), item.getStartingPrice(),
                minBidStep, startTime, endTime);
        if (!startTime.isAfter(now)) {
            auction.setStatus(AuctionStatus.RUNNING);
        }
        auctionRepository.save(auction);
        return Response.success(request.getRequestId(), "Auction created.", auctionJson(auction));
    }

    private Response placeBid(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.BIDDER);
        String auctionId = requiredString(data, "auctionId");
        refreshAuctionStatus(auctionRepository.findById(auctionId)
                .orElseThrow(() -> new ResourceNotFoundException("Auction was not found.")));
        BigDecimal amount = requiredDecimal(data, "amount");
        Bid bid = bidService.placeBid(auctionId, user.getId(), amount);

        JsonObject bidData = new JsonObject();
        bidData.addProperty("auctionId", bid.getAuctionId());
        bidData.addProperty("bidderId", bid.getBidderId());
        bidData.addProperty("amount", bid.getAmount().toPlainString());
        clientHandler.broadcast(Response.event("BID_UPDATED", "A new bid has been placed.", bidData));
        return Response.success(request.getRequestId(), "Bid placed.", bidData);
    }

    private void refreshAuctionStatuses() {
        auctionRepository.findAll().forEach(this::refreshAuctionStatus);
    }

    private void refreshAuctionStatus(Auction auction) {
        Instant now = clock.instant();
        AuctionStatus status = auction.getStatus();
        if ((status == AuctionStatus.OPEN || status == AuctionStatus.RUNNING)
                && !now.isBefore(auction.getEndTime())) {
            auction.setStatus(AuctionStatus.FINISHED);
            auctionRepository.save(auction);
        } else if (status == AuctionStatus.OPEN && !now.isBefore(auction.getStartTime())) {
            auction.setStatus(AuctionStatus.RUNNING);
            auctionRepository.save(auction);
        }
    }

    private User requireRole(ClientHandler clientHandler, UserRole role) {
        requireClient(clientHandler);
        User user = sessions.get(clientHandler);
        if (user == null) {
            throw new PermissionDeniedException("Please log in before making this request.");
        }
        if (user.getRole() != role) {
            throw new PermissionDeniedException("This request is not allowed for your account.");
        }
        return user;
    }

    private void requireClient(ClientHandler clientHandler) {
        if (clientHandler == null) {
            throw new IllegalArgumentException("Client session is required.");
        }
    }

    private Item buildItem(String sellerId, JsonObject data) {
        String name = requiredString(data, "name");
        String description = requiredString(data, "description");
        BigDecimal price = requiredDecimal(data, "startingPrice");
        ItemType type;
        try {
            type = ItemType.valueOf(requiredString(data, "type").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Product type must be ELECTRONICS, ART, or VEHICLE.");
        }

        return switch (type) {
            case ELECTRONICS -> new Electronics(sellerId, name, description, price,
                    requiredString(data, "brand"), requiredInteger(data, "warrantyMonths"));
            case ART -> new Art(sellerId, name, description, price,
                    requiredString(data, "artist"), requiredInteger(data, "creationYear"));
            case VEHICLE -> new Vehicle(sellerId, name, description, price,
                    requiredString(data, "brand"), requiredInteger(data, "manufactureYear"),
                    requiredInteger(data, "mileageKm"));
        };
    }

    private UserRole parseRole(String role) {
        try {
            return UserRole.valueOf(role.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Role must be BIDDER or SELLER.");
        }
    }

    private String requiredString(JsonObject data, String field) {
        JsonElement value = data.get(field);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isBlank()) {
            throw new IllegalArgumentException(field + " is required.");
        }
        return value.getAsString().trim();
    }

    private String optionalString(JsonObject data, String field) {
        JsonElement value = data.get(field);
        return value == null || value.isJsonNull() ? null : requiredString(data, field);
    }

    private BigDecimal requiredDecimal(JsonObject data, String field) {
        JsonElement value = data.get(field);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) {
            throw new IllegalArgumentException(field + " must be a number.");
        }
        try {
            return new BigDecimal(value.getAsString());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(field + " must be a valid number.");
        }
    }

    private BigDecimal optionalDecimal(JsonObject data, String field, BigDecimal defaultValue) {
        return data.has(field) && !data.get(field).isJsonNull()
                ? requiredDecimal(data, field) : defaultValue;
    }

    private int requiredInteger(JsonObject data, String field) {
        JsonElement value = data.get(field);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()
                || value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException(field + " must be a whole number.");
        }
        try {
            return Integer.parseInt(value.getAsString());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(field + " must be a whole number.");
        }
    }

    private Instant requiredInstant(JsonObject data, String field) {
        try {
            return Instant.parse(requiredString(data, field));
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(field + " must be an ISO-8601 timestamp.");
        }
    }

    private JsonObject userJson(User user) {
        JsonObject data = new JsonObject();
        data.addProperty("userId", user.getId());
        data.addProperty("username", user.getUsername());
        data.addProperty("role", user.getRole().name());
        return data;
    }

    private JsonObject itemJson(Item item) {
        JsonObject data = new JsonObject();
        data.addProperty("itemId", item.getId());
        data.addProperty("sellerId", item.getSellerId());
        data.addProperty("type", item.getType().name());
        data.addProperty("name", item.getName());
        data.addProperty("description", item.getDescription());
        data.addProperty("startingPrice", item.getStartingPrice().toPlainString());
        data.addProperty("descriptionText", item.describe());
        if (item instanceof Electronics electronics) {
            data.addProperty("brand", electronics.getBrand());
            data.addProperty("warrantyMonths", electronics.getWarrantyMonths());
        } else if (item instanceof Art art) {
            data.addProperty("artist", art.getArtist());
            data.addProperty("creationYear", art.getCreationYear());
        } else if (item instanceof Vehicle vehicle) {
            data.addProperty("brand", vehicle.getBrand());
            data.addProperty("manufactureYear", vehicle.getManufactureYear());
            data.addProperty("mileageKm", vehicle.getMileageKm());
        }
        return data;
    }

    private JsonObject auctionJson(Auction auction) {
        JsonObject data = new JsonObject();
        data.addProperty("auctionId", auction.getId());
        data.addProperty("itemId", auction.getItemId());
        data.addProperty("sellerId", auction.getSellerId());
        data.addProperty("startTime", auction.getStartTime().toString());
        data.addProperty("endTime", auction.getEndTime().toString());
        data.addProperty("status", auction.getStatus().name());
        data.addProperty("currentPrice", auction.getCurrentPrice().toPlainString());
        data.addProperty("minBidStep", auction.getMinBidStep().toPlainString());
        if (auction.getLeadingBidderId() != null) {
            data.addProperty("leadingBidderId", auction.getLeadingBidderId());
        }
        return data;
    }
}
