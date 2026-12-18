package com.auction.server;

import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.BidRepository;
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
import com.auction.common.model.AutoBidConfig;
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
import com.auction.server.network.ClientManager;
import com.auction.server.network.RequestHandler;
import com.auction.storage.integrity.DataIntegrityChecker;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionRequestHandler implements RequestHandler, AutoCloseable {
    private static final int MAX_CACHED_MUTATIONS = 2048;

    private final ProductService productService;
    private final UserManager userManager;
    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final BidService bidService;
    private final DataIntegrityChecker integrityChecker;
    private final Clock clock;
    private final AuctionLifecycleScheduler lifecycleScheduler;
    private final Map<ClientHandler, User> sessions = new ConcurrentHashMap<>();
    private final Map<String, Response> mutationResponseCache = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Response> eldest) {
                    return size() > MAX_CACHED_MUTATIONS;
                }
            });
    private volatile ClientManager activeClientManager;
    private volatile ClientHandler fallbackBroadcaster;
    private volatile boolean closed;

    public AuctionRequestHandler(ProductService productService, UserManager userManager,
                                 UserRepository userRepository, PasswordHasher passwordHasher,
                                 AuctionRepository auctionRepository, BidService bidService) {
        this(productService, userManager, userRepository, passwordHasher, auctionRepository,
                null, bidService, null, Clock.systemUTC(), 500L);
    }

    AuctionRequestHandler(ProductService productService, UserManager userManager,
                          UserRepository userRepository, PasswordHasher passwordHasher,
                          AuctionRepository auctionRepository, BidService bidService, Clock clock) {
        this(productService, userManager, userRepository, passwordHasher, auctionRepository,
                null, bidService, null, clock, 500L);
    }

    public AuctionRequestHandler(ProductService productService, UserManager userManager,
                                 UserRepository userRepository, PasswordHasher passwordHasher,
                                 AuctionRepository auctionRepository, BidRepository bidRepository,
                                 BidService bidService, DataIntegrityChecker integrityChecker,
                                 Clock clock, long schedulerIntervalMillis) {
        this.productService = Objects.requireNonNull(productService);
        this.userManager = Objects.requireNonNull(userManager);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.passwordHasher = Objects.requireNonNull(passwordHasher);
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
        this.bidRepository = bidRepository;
        this.bidService = Objects.requireNonNull(bidService);
        this.integrityChecker = integrityChecker;
        this.clock = Objects.requireNonNull(clock);
        this.lifecycleScheduler = new AuctionLifecycleScheduler(
                auctionRepository,
                bidService.getLockManager(),
                clock,
                (eventType, updatedAuction) -> {
                    String msg = "AUCTION_COMPLETED".equals(eventType)
                            ? "An auction has completed."
                            : "An auction is now running.";
                    broadcastEvent(null, Response.event(eventType, msg, auctionJson(updatedAuction, null)));
                },
                schedulerIntervalMillis
        );
    }

    @Override
    public void onServerStarted(ClientManager clientManager) {
        this.activeClientManager = clientManager;
        this.lifecycleScheduler.evaluateAll(false);
        this.lifecycleScheduler.start();
    }

    @Override
    public void onClientDisconnected(ClientHandler clientHandler) {
        if (clientHandler != null) {
            sessions.remove(clientHandler);
            if (activeClientManager != null) {
                activeClientManager.getSessionManager().closeSession(clientHandler);
            }
        }
    }

    @Override
    public Response handleRequest(Request request, ClientHandler clientHandler) {
        if (clientHandler != null) {
            fallbackBroadcaster = clientHandler;
            if (clientHandler.getClientManager() != null && activeClientManager == null) {
                activeClientManager = clientHandler.getClientManager();
            }
        }
        if (request == null || request.getCommand() == null || request.getCommand().isBlank()) {
            return Response.failure(request == null ? null : request.getRequestId(),
                    "Request is missing a command.");
        }

        try {
            String command = request.getCommand().trim().toUpperCase(Locale.ROOT);
            JsonObject data = request.getData();
            return switch (command) {
                case "PING" -> ping(request);
                case "REGISTER" -> register(request, data);
                case "LOGIN" -> login(request, data, clientHandler);
                case "LOGOUT" -> logout(request, clientHandler);
                case "UPDATE_PROFILE" -> updateProfile(request, data, clientHandler);
                case "CHANGE_PASSWORD" -> changePassword(request, data, clientHandler);
                case "GET_AUCTIONS" -> getAuctions(request, clientHandler);
                case "GET_PRODUCTS" -> getProducts(request);
                case "GET_PRODUCT" -> getProduct(request, data);
                case "GET_BID_HISTORY" -> getBidHistory(request, data, clientHandler);
                case "CREATE_PRODUCT" -> createProduct(request, data, clientHandler);
                case "UPDATE_PRODUCT" -> updateProduct(request, data, clientHandler);
                case "DELETE_PRODUCT" -> deleteProduct(request, data, clientHandler);
                case "CREATE_AUCTION" -> createAuction(request, data, clientHandler);
                case "PLACE_BID" -> placeBid(request, data, clientHandler);
                case "SET_AUTO_BID" -> setAutoBid(request, data, clientHandler, false);
                case "UPDATE_AUTO_BID" -> setAutoBid(request, data, clientHandler, true);
                case "CANCEL_AUTO_BID" -> cancelAutoBid(request, data, clientHandler);
                case "GET_MY_AUTO_BID" -> getMyAutoBid(request, data, clientHandler);
                case "GET_MY_ACTIVITY" -> getMyActivity(request, clientHandler);
                case "GET_USERS" -> getUsers(request, clientHandler);
                case "DELETE_USER" -> deleteUser(request, data, clientHandler);
                case "ADMIN_DELETE_PRODUCT" -> adminDeleteProduct(request, data, clientHandler);
                case "ADMIN_CANCEL_AUCTION" -> adminCancelAuction(request, data, clientHandler);
                case "GET_SYSTEM_STATUS" -> getSystemStatus(request, clientHandler);
                default -> Response.failure(request.getRequestId(), "Unknown command: " + command);
            };
        } catch (AuctionException | IllegalArgumentException exception) {
            return Response.failure(request.getRequestId(), exception.getMessage());
        }
    }

    private Response ping(Request request) {
        JsonObject pong = new JsonObject();
        pong.addProperty("serverTime", clock.instant().toString());
        return Response.success(request.getRequestId(), "PONG", pong);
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
            return Response.success(request.getRequestId(), "Registration successful.", userJson(user));
        }
    }

    private Response login(Request request, JsonObject data, ClientHandler clientHandler) {
        requireClient(clientHandler);
        String username = requiredString(data, "username");
        String password = requiredString(data, "password");
        User user = userRepository.findByUsername(username)
                .filter(candidate -> passwordHasher.verifyPassword(password, candidate.getPasswordHash()))
                .orElse(null);
        if (user == null) {
            return Response.failure(request.getRequestId(), "Username or password is incorrect.");
        }

        sessions.put(clientHandler, user);
        if (activeClientManager != null) {
            activeClientManager.getSessionManager().authenticate(clientHandler, user);
        }
        return Response.success(request.getRequestId(), "Login successful.", userJson(user));
    }

    private Response logout(Request request, ClientHandler clientHandler) {
        requireClient(clientHandler);
        sessions.remove(clientHandler);
        if (activeClientManager != null) {
            activeClientManager.getSessionManager().logout(clientHandler);
        }
        return Response.success(request.getRequestId(), "Logout successful.", new JsonObject());
    }

    private Response updateProfile(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireAuthenticated(clientHandler);
        String username = requiredString(data, "username");
        String email = requiredString(data, "email");
        if (!isValidUsername(username)) {
            throw new IllegalArgumentException("Username must contain 3–50 valid characters.");
        }
        if (!isValidEmail(email)) {
            throw new IllegalArgumentException("A valid email address is required.");
        }
        synchronized (userManager) {
            User duplicate = userRepository.findByUsername(username).orElse(null);
            if (duplicate != null && !duplicate.getId().equals(user.getId())) {
                throw new DuplicateResourceException("Username is already registered.");
            }
            userManager.removeCachedUser(user.getId());
            user.setUsername(username.trim());
            user.setEmail(email.trim());
            userRepository.save(user);
            userManager.synchronizeUser(user);
        }
        return Response.success(request.getRequestId(), "Profile updated.", userJson(user));
    }

    private Response changePassword(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireAuthenticated(clientHandler);
        String currentPassword = requiredString(data, "currentPassword");
        String newPassword = requiredString(data, "newPassword");
        if (newPassword.length() < 8 || newPassword.length() > 1024) {
            throw new IllegalArgumentException("New password must contain between 8 and 1024 characters.");
        }
        if (!passwordHasher.verifyPassword(currentPassword, user.getPasswordHash())) {
            throw new PermissionDeniedException("Current password is incorrect.");
        }
        synchronized (userManager) {
            user.setPasswordHash(passwordHasher.hashPassword(newPassword));
            userRepository.save(user);
            userManager.synchronizeUser(user);
        }
        return Response.success(request.getRequestId(), "Password changed successfully.", userJson(user));
    }

    private Response getAuctions(Request request, ClientHandler clientHandler) {
        lifecycleScheduler.evaluateAll(true);
        User viewer = clientHandler == null ? null : sessions.get(clientHandler);
        JsonArray auctions = new JsonArray();
        auctionRepository.findAll().stream()
                .sorted(Comparator.comparing(Auction::getEndTime))
                .forEach(auction -> auctions.add(auctionJson(auction, viewer)));
        JsonObject data = new JsonObject();
        data.add("auctions", auctions);
        data.addProperty("serverTime", clock.instant().toString());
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

    private Response getBidHistory(Request request, JsonObject data, ClientHandler clientHandler) {
        User viewer = requireAuthenticated(clientHandler);
        String auctionId = requiredString(data, "auctionId");
        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new ResourceNotFoundException("Auction was not found."));
        Auction refreshed = lifecycleScheduler.evaluateOne(auction.getId(), true);
        if (refreshed != null) {
            auction = refreshed;
        }
        JsonArray bids = new JsonArray();
        for (Bid bid : bidService.getBidHistory(auctionId)) {
            JsonObject bidData = new JsonObject();
            bidData.addProperty("bidId", bid.getId());
            bidData.addProperty("amount", bid.getAmount().toPlainString());
            bidData.addProperty("placedAt", bid.getPlacedAt().toString());
            boolean isYours = viewer.getId().equals(bid.getBidderId());
            bidData.addProperty("isYourBid", isYours);
            bidData.addProperty("bidType", bid.getBidType().name());
            bidData.addProperty("bidderLabel", isYours ? "You" : maskedBidderLabel(bid.getBidderId(), viewer));
            if (viewer.getRole() == UserRole.ADMIN) {
                bidData.addProperty("bidderId", bid.getBidderId());
            }
            bids.add(bidData);
        }
        JsonObject result = new JsonObject();
        result.addProperty("auctionId", auctionId);
        result.add("bids", bids);
        result.add("auction", auctionJson(auction, viewer));
        return Response.success(request.getRequestId(), "Bid history loaded.", result);
    }

    private Response createProduct(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        Response cached = findCachedMutation(user.getId(), "CREATE_PRODUCT", request.getRequestId());
        if (cached != null) {
            return cached;
        }
        Item item = buildItem(user.getId(), data);
        applyImage(item, data);
        item = productService.createProduct(user.getId(), item);
        JsonObject payload = itemJson(item);
        broadcastEvent(clientHandler, Response.event("PRODUCT_CREATED", "A product was created.", payload));
        Response response = Response.success(request.getRequestId(), "Product created.", payload);
        storeCachedMutation(user.getId(), "CREATE_PRODUCT", request.getRequestId(), response);
        return response;
    }

    private Response updateProduct(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        Item item = productService.updateProduct(
                user.getId(),
                requiredString(data, "itemId"),
                requiredString(data, "name"),
                requiredString(data, "description"),
                requiredDecimal(data, "startingPrice"),
                target -> {
                    applyImage(target, data);
                    applyOptionalCategoryFields(target, data);
                }
        );
        JsonObject payload = itemJson(item);
        broadcastEvent(clientHandler, Response.event("PRODUCT_UPDATED", "A product was updated.", payload));
        return Response.success(request.getRequestId(), "Product updated.", payload);
    }

    private Response deleteProduct(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        String itemId = requiredString(data, "itemId");
        productService.deleteProduct(user.getId(), itemId);
        JsonObject eventData = new JsonObject();
        eventData.addProperty("itemId", itemId);
        broadcastEvent(clientHandler, Response.event("PRODUCT_DELETED", "A product was deleted.", eventData));
        return Response.success(request.getRequestId(), "Product deleted.", eventData);
    }

    private Response createAuction(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.SELLER);
        Response cached = findCachedMutation(user.getId(), "CREATE_AUCTION", request.getRequestId());
        if (cached != null) {
            return cached;
        }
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
        JsonObject payload = auctionJson(auction, null);
        broadcastEvent(clientHandler, Response.event("AUCTION_CREATED", "An auction was created.", payload));
        Response response = Response.success(request.getRequestId(), "Auction created.", auctionJson(auction, user));
        storeCachedMutation(user.getId(), "CREATE_AUCTION", request.getRequestId(), response);
        return response;
    }

    private Response placeBid(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.BIDDER);
        Response cached = findCachedMutation(user.getId(), "PLACE_BID", request.getRequestId());
        if (cached != null) {
            return cached;
        }

        String auctionId = requiredString(data, "auctionId");
        if (auctionRepository.findById(auctionId).isEmpty()) {
            throw new ResourceNotFoundException("Auction was not found.");
        }
        lifecycleScheduler.evaluateOne(auctionId, true);
        BigDecimal amount = requiredDecimal(data, "amount");

        BidService.BidOutcome outcome = bidService.placeBidDetailed(
                auctionId, user.getId(), amount, request.getRequestId());
        Auction updatedAuction = outcome.auctionSnapshot();

        JsonObject publicBidEvent = new JsonObject();
        publicBidEvent.addProperty("auctionId", updatedAuction.getId());
        publicBidEvent.addProperty("bidderId", updatedAuction.getLeadingBidderId());
        publicBidEvent.addProperty("leadingBidderLabel", maskedBidderLabel(updatedAuction.getLeadingBidderId(), null));
        publicBidEvent.addProperty("amount", updatedAuction.getCurrentPrice().toPlainString());
        publicBidEvent.addProperty("currentPrice", updatedAuction.getCurrentPrice().toPlainString());
        publicBidEvent.addProperty("minimumNextBid",
                bidService.getProxyBidEngine().minimumNextBid(updatedAuction).toPlainString());
        publicBidEvent.addProperty("endTime", updatedAuction.getEndTime().toString());
        publicBidEvent.addProperty("extensionCount", updatedAuction.getExtensionCount());
        publicBidEvent.addProperty("autoBidTriggered", outcome.autoBidTriggered());

        broadcastEvent(clientHandler, Response.event("BID_UPDATED", "A new bid has been placed.", publicBidEvent));
        if (outcome.autoBidTriggered()) {
            broadcastEvent(clientHandler, Response.event("AUTO_BID_UPDATED",
                    "An automatic proxy bid updated the leading price.", publicBidEvent));
        }
        if (outcome.extended()) {
            broadcastEvent(clientHandler, Response.event("AUCTION_EXTENDED",
                    "Anti-sniping extended the auction end time.", extensionEventJson(updatedAuction)));
        }

        JsonObject callerPayload = publicBidEvent.deepCopy();
        callerPayload.addProperty("outbidByAutoBid", outcome.outbidByAutoBid());
        callerPayload.addProperty("isLeading", user.getId().equals(updatedAuction.getLeadingBidderId()));
        callerPayload.addProperty("extended", outcome.extended());
        String message = outcome.outbidByAutoBid()
                ? "Your bid was surpassed by an active automatic proxy bid."
                : (outcome.extended() ? "Bid placed. Anti-sniping extended the auction timer." : "Bid placed.");
        Response response = Response.success(request.getRequestId(), message, callerPayload);
        storeCachedMutation(user.getId(), "PLACE_BID", request.getRequestId(), response);
        return response;
    }

    private Response setAutoBid(Request request, JsonObject data,
                                ClientHandler clientHandler, boolean requireExisting) {
        User user = requireRole(clientHandler, UserRole.BIDDER);
        String commandKey = requireExisting ? "UPDATE_AUTO_BID" : "SET_AUTO_BID";
        Response cached = findCachedMutation(user.getId(), commandKey, request.getRequestId());
        if (cached != null) {
            return cached;
        }

        String auctionId = requiredString(data, "auctionId");
        if (auctionRepository.findById(auctionId).isEmpty()) {
            throw new ResourceNotFoundException("Auction was not found.");
        }
        lifecycleScheduler.evaluateOne(auctionId, true);
        BigDecimal maxAmount = requiredDecimal(data, "maxAmount");

        BidService.AutoBidOutcome outcome = requireExisting
                ? bidService.updateAutoBid(auctionId, user.getId(), maxAmount, request.getRequestId())
                : bidService.setAutoBid(auctionId, user.getId(), maxAmount, request.getRequestId());
        Auction updatedAuction = outcome.auctionSnapshot();

        if (outcome.priceChanged()) {
            // Broadcast strictly public auction price/leader changes — NEVER include maxAmount!
            JsonObject publicAutoEvent = new JsonObject();
            publicAutoEvent.addProperty("auctionId", updatedAuction.getId());
            publicAutoEvent.addProperty("bidderId", updatedAuction.getLeadingBidderId());
            publicAutoEvent.addProperty("leadingBidderLabel", maskedBidderLabel(updatedAuction.getLeadingBidderId(), null));
            publicAutoEvent.addProperty("amount", updatedAuction.getCurrentPrice().toPlainString());
            publicAutoEvent.addProperty("currentPrice", updatedAuction.getCurrentPrice().toPlainString());
            publicAutoEvent.addProperty("minimumNextBid",
                    bidService.getProxyBidEngine().minimumNextBid(updatedAuction).toPlainString());
            publicAutoEvent.addProperty("endTime", updatedAuction.getEndTime().toString());
            publicAutoEvent.addProperty("extensionCount", updatedAuction.getExtensionCount());
            publicAutoEvent.addProperty("status", updatedAuction.getStatus().name());
            broadcastEvent(clientHandler, Response.event("AUTO_BID_UPDATED",
                    "Automatic proxy bidding updated the current price.", publicAutoEvent));
            if (outcome.extended()) {
                broadcastEvent(clientHandler, Response.event("AUCTION_EXTENDED",
                        "Anti-sniping extended the auction end time.", extensionEventJson(updatedAuction)));
            }
        }

        // Private response returned ONLY to the authenticated bidder configuring their own limit.
        JsonObject privateResult = privateAutoBidJson(outcome.privateConfig(), updatedAuction, user.getId());
        privateResult.addProperty("extended", outcome.extended());
        privateResult.addProperty("priceChanged", outcome.priceChanged());
        boolean leading = user.getId().equals(updatedAuction.getLeadingBidderId());
        String msg = leading
                ? "Automatic proxy bid active. You are currently leading at "
                  + updatedAuction.getCurrentPrice().toPlainString() + " VND."
                : "Automatic proxy bid recorded, but another bidder holds a higher or earlier maximum limit.";
        Response response = Response.success(request.getRequestId(), msg, privateResult);
        storeCachedMutation(user.getId(), commandKey, request.getRequestId(), response);
        return response;
    }

    private Response cancelAutoBid(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.BIDDER);
        String auctionId = requiredString(data, "auctionId");
        bidService.cancelAutoBid(auctionId, user.getId());
        JsonObject result = new JsonObject();
        result.addProperty("auctionId", auctionId);
        result.addProperty("active", false);
        return Response.success(request.getRequestId(),
                "Automatic proxy bidding canceled. Existing public bids remain valid.", result);
    }

    private Response getMyAutoBid(Request request, JsonObject data, ClientHandler clientHandler) {
        User user = requireRole(clientHandler, UserRole.BIDDER);
        String auctionId = requiredString(data, "auctionId");
        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new ResourceNotFoundException("Auction was not found."));
        Optional<AutoBidConfig> configOpt = bidService.getAutoBidForBidder(auctionId, user.getId());
        JsonObject result = new JsonObject();
        result.addProperty("auctionId", auctionId);
        if (configOpt.isPresent()) {
            result = privateAutoBidJson(configOpt.get(), auction, user.getId());
        } else {
            result.addProperty("active", false);
            result.addProperty("isLeading", user.getId().equals(auction.getLeadingBidderId()));
        }
        return Response.success(request.getRequestId(), "Auto-bid status loaded.", result);
    }

    private Response getMyActivity(Request request, ClientHandler clientHandler) {
        User user = requireAuthenticated(clientHandler);
        lifecycleScheduler.evaluateAll(true);

        List<Auction> allAuctions = auctionRepository.findAll();
        Map<String, Item> itemsById = new LinkedHashMap<>();
        for (Item item : productService.getAllProducts()) {
            itemsById.put(item.getId(), item);
        }

        int leadingCount = 0;
        int wonCount = 0;
        int participatedCount = 0;
        JsonArray recentBids = new JsonArray();
        for (Auction auction : allAuctions) {
            if (user.getId().equals(auction.getLeadingBidderId())) {
                if (auction.getStatus() == AuctionStatus.RUNNING) {
                    leadingCount++;
                } else if (auction.getStatus() == AuctionStatus.FINISHED || auction.getStatus() == AuctionStatus.PAID) {
                    wonCount++;
                }
            }
            List<Bid> history = bidService.getBidHistory(auction.getId());
            boolean userBidHere = false;
            for (int i = history.size() - 1; i >= 0; i--) {
                Bid bid = history.get(i);
                if (user.getId().equals(bid.getBidderId())) {
                    userBidHere = true;
                    if (recentBids.size() < 15) {
                        Item item = itemsById.get(auction.getItemId());
                        JsonObject entry = new JsonObject();
                        entry.addProperty("auctionId", auction.getId());
                        entry.addProperty("productName", item != null ? item.getName() : auction.getItemId());
                        entry.addProperty("amount", bid.getAmount().toPlainString());
                        entry.addProperty("placedAt", bid.getPlacedAt().toString());
                        entry.addProperty("bidType", bid.getBidType().name());
                        entry.addProperty("auctionStatus", auction.getStatus().name());
                        entry.addProperty("isLeading", user.getId().equals(auction.getLeadingBidderId()));
                        recentBids.add(entry);
                    }
                }
            }
            if (userBidHere) {
                participatedCount++;
            }
        }

        JsonArray myAutoBids = new JsonArray();
        if (user.getRole() == UserRole.BIDDER) {
            for (AutoBidConfig config : bidService.getActiveAutoBidsByBidder(user.getId())) {
                Auction auction = auctionRepository.findById(config.getAuctionId()).orElse(null);
                if (auction == null) {
                    continue;
                }
                Item item = itemsById.get(auction.getItemId());
                JsonObject autoJson = privateAutoBidJson(config, auction, user.getId());
                autoJson.addProperty("productName", item != null ? item.getName() : auction.getItemId());
                autoJson.addProperty("auctionStatus", auction.getStatus().name());
                myAutoBids.add(autoJson);
            }
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("leadingCount", leadingCount);
        payload.addProperty("wonCount", wonCount);
        payload.addProperty("participatedCount", participatedCount);
        payload.addProperty("activeAutoBidCount", myAutoBids.size());
        payload.add("recentBids", recentBids);
        payload.add("autoBids", myAutoBids);
        return Response.success(request.getRequestId(), "User activity loaded.", payload);
    }

    private Response getUsers(Request request, ClientHandler clientHandler) {
        requireRole(clientHandler, UserRole.ADMIN);
        JsonArray users = new JsonArray();
        userRepository.findAll().stream()
                .sorted((left, right) -> left.getUsername().compareToIgnoreCase(right.getUsername()))
                .forEach(user -> users.add(userJson(user)));
        JsonObject result = new JsonObject();
        result.add("users", users);
        return Response.success(request.getRequestId(), "Users loaded.", result);
    }

    private Response deleteUser(Request request, JsonObject data, ClientHandler clientHandler) {
        User administrator = requireRole(clientHandler, UserRole.ADMIN);
        String targetId = requiredString(data, "userId");
        if (administrator.getId().equals(targetId)) {
            throw new PermissionDeniedException("An administrator cannot delete their own active account.");
        }
        User target = userRepository.findById(targetId)
                .orElseThrow(() -> new ResourceNotFoundException("User was not found."));
        if (target.getRole() == UserRole.ADMIN) {
            throw new PermissionDeniedException("Administrator accounts cannot be deleted through this action.");
        }
        if (target.getRole() == UserRole.SELLER
                && (productService.getAllProducts().stream()
                        .anyMatch(item -> targetId.equals(item.getSellerId()))
                    || auctionRepository.findAll().stream()
                        .anyMatch(auction -> targetId.equals(auction.getSellerId())))) {
            throw new PermissionDeniedException(
                    "This seller still has product or auction records. Remove eligible products or retain the account for auction history.");
        }
        boolean hasBids = auctionRepository.findAll().stream()
                .anyMatch(auction -> bidService.getBidHistory(auction.getId()).stream()
                        .anyMatch(bid -> targetId.equals(bid.getBidderId())));
        if (hasBids) {
            throw new PermissionDeniedException(
                    "This bidder has recorded bid history and must be retained for audit integrity.");
        }
        userRepository.deleteById(targetId);
        userManager.removeCachedUser(targetId);
        sessions.entrySet().removeIf(entry -> targetId.equals(entry.getValue().getId()));
        return Response.success(request.getRequestId(), "User deleted.", new JsonObject());
    }

    private Response adminDeleteProduct(Request request, JsonObject data, ClientHandler clientHandler) {
        requireRole(clientHandler, UserRole.ADMIN);
        String itemId = requiredString(data, "itemId");
        productService.deleteProductAsAdministrator(itemId);
        JsonObject eventData = new JsonObject();
        eventData.addProperty("itemId", itemId);
        broadcastEvent(clientHandler, Response.event("PRODUCT_DELETED",
                "A product was deleted by an administrator.", eventData));
        return Response.success(request.getRequestId(), "Product deleted by administrator.", eventData);
    }

    private Response adminCancelAuction(Request request, JsonObject data, ClientHandler clientHandler) {
        requireRole(clientHandler, UserRole.ADMIN);
        String auctionId = requiredString(data, "auctionId");
        Auction canceled = bidService.getLockManager().withLock(auctionId, () -> {
            Auction auction = auctionRepository.findById(auctionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Auction was not found."));
            Instant now = clock.instant();
            if (auction.getStatus() == AuctionStatus.OPEN && !now.isBefore(auction.getStartTime())) {
                auction.setStatus(AuctionStatus.RUNNING);
                auctionRepository.save(auction);
            }
            if (auction.getStatus() != AuctionStatus.OPEN) {
                throw new IllegalArgumentException("Only an upcoming auction can be canceled by this operation.");
            }
            auction.setStatus(AuctionStatus.CANCELED);
            auctionRepository.save(auction);
            return auction.copy();
        });
        JsonObject payload = auctionJson(canceled, null);
        broadcastEvent(clientHandler, Response.event("AUCTION_CANCELLED", "An auction was canceled.", payload));
        return Response.success(request.getRequestId(), "Auction canceled.", payload);
    }

    private Response getSystemStatus(Request request, ClientHandler clientHandler) {
        requireRole(clientHandler, UserRole.ADMIN);
        JsonObject status = new JsonObject();
        status.addProperty("serverTimeUtc", clock.instant().toString());
        status.addProperty("javaVersion", System.getProperty("java.version", "unknown"));
        status.addProperty("connectedClients", activeClientManager != null
                ? activeClientManager.getClientCount() : sessions.size());
        status.addProperty("authenticatedSessions", sessions.size());
        status.addProperty("schedulerRunning", lifecycleScheduler.isRunning());
        status.addProperty("antiSnipingWindowSeconds",
                bidService.getAntiSnipingPolicy().getExtensionWindow().toSeconds());
        status.addProperty("antiSnipingExtensionSeconds",
                bidService.getAntiSnipingPolicy().getExtensionDuration().toSeconds());
        List<String> problems = integrityChecker != null
                ? integrityChecker.check()
                : (bidRepository != null
                    ? new DataIntegrityChecker(auctionRepository, bidRepository).check()
                    : List.of());
        status.addProperty("integrityHealthy", problems.isEmpty());
        JsonArray issues = new JsonArray();
        problems.forEach(issues::add);
        status.add("integrityIssues", issues);
        return Response.success(request.getRequestId(), "System status loaded.", status);
    }

    private void broadcastEvent(ClientHandler caller, Response event) {
        if (closed || event == null) {
            return;
        }
        ClientManager manager = activeClientManager;
        if (manager != null && manager.getClientCount() > 0) {
            manager.broadcast(event);
            return;
        }
        if (caller != null) {
            caller.broadcast(event);
            return;
        }
        ClientHandler fallback = fallbackBroadcaster;
        if (fallback != null) {
            fallback.broadcast(event);
        }
    }

    @Override
    public void close() {
        closed = true;
        lifecycleScheduler.close();
        sessions.clear();
    }

    private Response findCachedMutation(String userId, String command, String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        return mutationResponseCache.get(userId + ":" + command + ":" + requestId.trim());
    }

    private void storeCachedMutation(String userId, String command, String requestId, Response response) {
        if (requestId == null || requestId.isBlank() || response == null || !response.isSuccess()) {
            return;
        }
        mutationResponseCache.put(userId + ":" + command + ":" + requestId.trim(), response);
    }

    private User requireRole(ClientHandler clientHandler, UserRole role) {
        User user = requireAuthenticated(clientHandler);
        if (user.getRole() != role) {
            throw new PermissionDeniedException("This request is not allowed for your account.");
        }
        return user;
    }

    private User requireAuthenticated(ClientHandler clientHandler) {
        requireClient(clientHandler);
        User user = sessions.get(clientHandler);
        if (user == null) {
            throw new PermissionDeniedException("Please log in before making this request.");
        }
        return user;
    }

    private static boolean isValidUsername(String value) {
        return value != null && value.trim().matches("[A-Za-z0-9._-]{3,50}");
    }

    private static boolean isValidEmail(String value) {
        return value != null && value.length() <= 254
                && value.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    }

    private void requireClient(ClientHandler clientHandler) {
        if (clientHandler == null) {
            throw new IllegalArgumentException("Client session is required.");
        }
    }

    private void applyImage(Item item, JsonObject data) {
        if (!data.has("imageData") || data.get("imageData").isJsonNull()) {
            return;
        }
        String image = data.get("imageData").getAsString();
        if (image.length() > 1_500_000) {
            throw new IllegalArgumentException("Product image is too large. Please choose an image under 1 MB.");
        }
        if (!image.isBlank() && !image.matches("^[A-Za-z0-9+/]+={0,2}$")) {
            throw new IllegalArgumentException("Product image data is invalid.");
        }
        item.setImageData(image.isBlank() ? null : image);
    }

    private void applyOptionalCategoryFields(Item item, JsonObject data) {
        if (item instanceof Electronics electronics) {
            if (data.has("brand") && !data.get("brand").isJsonNull()) {
                electronics.setBrand(requiredString(data, "brand"));
            }
            if (data.has("warrantyMonths") && !data.get("warrantyMonths").isJsonNull()) {
                electronics.setWarrantyMonths(requiredInteger(data, "warrantyMonths"));
            }
        } else if (item instanceof Art art) {
            if (data.has("artist") && !data.get("artist").isJsonNull()) {
                art.setArtist(requiredString(data, "artist"));
            }
            if (data.has("creationYear") && !data.get("creationYear").isJsonNull()) {
                art.setCreationYear(requiredInteger(data, "creationYear"));
            }
        } else if (item instanceof Vehicle vehicle) {
            if (data.has("brand") && !data.get("brand").isJsonNull()) {
                vehicle.setBrand(requiredString(data, "brand"));
            }
            if (data.has("manufactureYear") && !data.get("manufactureYear").isJsonNull()) {
                vehicle.setManufactureYear(requiredInteger(data, "manufactureYear"));
            }
            if (data.has("mileageKm") && !data.get("mileageKm").isJsonNull()) {
                vehicle.setMileageKm(requiredInteger(data, "mileageKm"));
            }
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

    private String maskedBidderLabel(String bidderId, User viewer) {
        if (bidderId == null || bidderId.isBlank()) {
            return "No bids yet";
        }
        if (viewer != null && viewer.getId().equals(bidderId)) {
            return "You";
        }
        Optional<User> bidder = userRepository.findById(bidderId);
        if (viewer != null && viewer.getRole() == UserRole.ADMIN && bidder.isPresent()) {
            return bidder.get().getUsername();
        }
        if (bidder.isPresent()) {
            String uname = bidder.get().getUsername();
            if (uname.length() <= 3) {
                return uname.charAt(0) + "***";
            }
            return uname.substring(0, 2) + "***" + uname.charAt(uname.length() - 1);
        }
        String suffix = bidderId.length() > 4 ? bidderId.substring(bidderId.length() - 4) : bidderId;
        return "Bidder ••" + suffix;
    }

    private JsonObject privateAutoBidJson(AutoBidConfig config, Auction auction, String viewerId) {
        JsonObject data = new JsonObject();
        data.addProperty("autoBidId", config.getId());
        data.addProperty("auctionId", config.getAuctionId());
        data.addProperty("maxAmount", config.getMaxAmount().toPlainString());
        data.addProperty("active", config.isActive());
        data.addProperty("createdAt", config.getCreatedAt().toString());
        data.addProperty("updatedAt", config.getUpdatedAt().toString());
        data.addProperty("currentPrice", auction.getCurrentPrice().toPlainString());
        data.addProperty("isLeading", viewerId.equals(auction.getLeadingBidderId()));
        data.addProperty("endTime", auction.getEndTime().toString());
        data.addProperty("extensionCount", auction.getExtensionCount());
        return data;
    }

    private JsonObject extensionEventJson(Auction auction) {
        JsonObject data = new JsonObject();
        data.addProperty("auctionId", auction.getId());
        data.addProperty("endTime", auction.getEndTime().toString());
        data.addProperty("originalEndTime", auction.getOriginalEndTime().toString());
        data.addProperty("extensionCount", auction.getExtensionCount());
        data.addProperty("currentPrice", auction.getCurrentPrice().toPlainString());
        data.addProperty("minimumNextBid",
                bidService.getProxyBidEngine().minimumNextBid(auction).toPlainString());
        data.addProperty("status", auction.getStatus().name());
        if (auction.getLeadingBidderId() != null) {
            data.addProperty("leadingBidderId", auction.getLeadingBidderId());
            data.addProperty("leadingBidderLabel", maskedBidderLabel(auction.getLeadingBidderId(), null));
        }
        return data;
    }

    private JsonObject userJson(User user) {
        JsonObject data = new JsonObject();
        data.addProperty("userId", user.getId());
        data.addProperty("username", user.getUsername());
        data.addProperty("role", user.getRole().name());
        if (user.getEmail() != null) {
            data.addProperty("email", user.getEmail());
        }
        if (user.getCreatedAt() != null) {
            data.addProperty("createdAt", user.getCreatedAt().toString());
        }
        if (user instanceof Seller seller) {
            data.addProperty("shopName", seller.getShopName());
        }
        return data;
    }

    private JsonObject itemJson(Item item) {
        JsonObject data = new JsonObject();
        data.addProperty("itemId", item.getId());
        data.addProperty("sellerId", item.getSellerId());
        userRepository.findById(item.getSellerId()).ifPresent(seller -> {
            data.addProperty("sellerName", seller.getUsername());
            if (seller instanceof Seller s && s.getShopName() != null) {
                data.addProperty("shopName", s.getShopName());
            }
        });
        data.addProperty("type", item.getType().name());
        data.addProperty("name", item.getName());
        data.addProperty("description", item.getDescription());
        data.addProperty("startingPrice", item.getStartingPrice().toPlainString());
        data.addProperty("descriptionText", item.describe());
        if (item.getImageData() != null && !item.getImageData().isBlank()) {
            data.addProperty("imageData", item.getImageData());
        }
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

    private JsonObject auctionJson(Auction auction, User viewer) {
        JsonObject data = new JsonObject();
        data.addProperty("auctionId", auction.getId());
        data.addProperty("itemId", auction.getItemId());
        data.addProperty("sellerId", auction.getSellerId());
        userRepository.findById(auction.getSellerId()).ifPresent(seller -> {
            data.addProperty("sellerName", seller.getUsername());
            if (seller instanceof Seller s && s.getShopName() != null) {
                data.addProperty("shopName", s.getShopName());
            }
        });
        data.addProperty("startingPrice", auction.getStartingPrice().toPlainString());
        data.addProperty("startTime", auction.getStartTime().toString());
        data.addProperty("endTime", auction.getEndTime().toString());
        data.addProperty("originalEndTime", auction.getOriginalEndTime().toString());
        data.addProperty("extensionCount", auction.getExtensionCount());
        data.addProperty("status", auction.getStatus().name());
        data.addProperty("currentPrice", auction.getCurrentPrice().toPlainString());
        data.addProperty("minBidStep", auction.getMinBidStep().toPlainString());
        data.addProperty("minimumNextBid",
                bidService.getProxyBidEngine().minimumNextBid(auction).toPlainString());
        data.addProperty("bidCount", bidService.getBidHistory(auction.getId()).size());
        if (auction.getLeadingBidderId() != null) {
            data.addProperty("leadingBidderId", auction.getLeadingBidderId());
            data.addProperty("leadingBidderLabel", maskedBidderLabel(auction.getLeadingBidderId(), viewer));
            if (viewer != null) {
                data.addProperty("isLeading", viewer.getId().equals(auction.getLeadingBidderId()));
            }
        } else if (viewer != null) {
            data.addProperty("isLeading", false);
        }
        return data;
    }
}
