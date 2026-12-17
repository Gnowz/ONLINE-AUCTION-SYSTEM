package com.auction.server;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.service.BidService;
import com.auction.common.model.Admin;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.auction.product.service.ProductService;
import com.auction.server.network.ClientHandler;
import com.auction.server.network.ClientManager;
import com.auction.storage.StorageContext;
import com.auction.user.service.PasswordHasher;
import com.auction.user.service.UserManager;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuctionRequestHandlerTest {
    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");

    @TempDir
    Path tempDirectory;

    private StorageContext storage;
    private AuctionRequestHandler handler;
    private TestClientHandler sellerClient;

    @BeforeEach
    void setUp() {
        storage = new StorageContext(tempDirectory);
        handler = createHandler(new UserManager());
        sellerClient = new TestClientHandler();
    }

    @Test
    void sellerCanRegisterLoginCreateProductAndCreateAuction() {
        Response registered = handler.handleRequest(request("REGISTER", object(
                "username", "seller01",
                "password", "password123",
                "email", "seller@example.com",
                "role", "SELLER",
                "shopName", "Seller Shop")), sellerClient);
        assertTrue(registered.isSuccess(), registered.getMessage());

        Response login = handler.handleRequest(request("LOGIN", object(
                "username", "seller01", "password", "password123")), sellerClient);
        assertTrue(login.isSuccess(), login.getMessage());

        Response product = handler.handleRequest(request("CREATE_PRODUCT", object(
                "type", "ELECTRONICS",
                "name", "Laptop",
                "description", "A used laptop",
                "startingPrice", "100.00",
                "brand", "Example",
                "warrantyMonths", 12)), sellerClient);
        assertTrue(product.isSuccess(), product.getMessage());
        String itemId = product.getData().get("itemId").getAsString();
        assertEquals(1, storage.items().findAll().size());

        Response auction = handler.handleRequest(request("CREATE_AUCTION", object(
                "itemId", itemId,
                "startTime", NOW.toString(),
                "endTime", NOW.plusSeconds(600).toString(),
                "minBidStep", "5.00")), sellerClient);
        assertTrue(auction.isSuccess(), auction.getMessage());
        assertNotNull(storage.auctions().findById(
                auction.getData().get("auctionId").getAsString()).orElse(null));

        Response update = handler.handleRequest(request("UPDATE_PRODUCT", object(
                "itemId", itemId,
                "name", "Changed laptop",
                "description", "Changed",
                "startingPrice", "110.00")), sellerClient);
        assertFalse(update.isSuccess());
    }

    @Test
    void registeredAccountsCanLogInAfterServerManagerIsRecreated() {
        Response registered = handler.handleRequest(request("REGISTER", object(
                "username", "seller02",
                "password", "password123",
                "email", "seller2@example.com",
                "role", "SELLER",
                "shopName", "Second Shop")), sellerClient);
        assertTrue(registered.isSuccess(), registered.getMessage());

        AuctionRequestHandler restartedHandler = createHandler(new UserManager());
        TestClientHandler anotherClient = new TestClientHandler();
        Response login = restartedHandler.handleRequest(request("LOGIN", object(
                "username", "seller02", "password", "password123")), anotherClient);

        assertTrue(login.isSuccess(), login.getMessage());
        assertEquals("SELLER", login.getData().get("role").getAsString());
    }

    @Test
    void bidderCanPlaceBidAndConnectedClientsReceiveAnEvent() {
        registerAndLoginSeller();
        Response product = handler.handleRequest(request("CREATE_PRODUCT", object(
                "type", "ART",
                "name", "Painting",
                "description", "Original artwork",
                "startingPrice", "100.00",
                "artist", "Artist",
                "creationYear", 2020)), sellerClient);
        assertTrue(product.isSuccess(), product.getMessage());

        Response auction = handler.handleRequest(request("CREATE_AUCTION", object(
                "itemId", product.getData().get("itemId").getAsString(),
                "startTime", NOW.toString(),
                "endTime", NOW.plusSeconds(600).toString(),
                "minBidStep", "5.00")), sellerClient);
        assertTrue(auction.isSuccess(), auction.getMessage());

        TestClientHandler bidderClient = new TestClientHandler();
        Response registered = handler.handleRequest(request("REGISTER", object(
                "username", "bidder01",
                "password", "password123",
                "email", "bidder@example.com",
                "role", "BIDDER")), bidderClient);
        assertTrue(registered.isSuccess(), registered.getMessage());
        Response login = handler.handleRequest(request("LOGIN", object(
                "username", "bidder01", "password", "password123")), bidderClient);
        assertTrue(login.isSuccess(), login.getMessage());

        Response bid = handler.handleRequest(request("PLACE_BID", object(
                "auctionId", auction.getData().get("auctionId").getAsString(),
                "amount", "100.00")), bidderClient);
        assertTrue(bid.isSuccess(), bid.getMessage());
        assertEquals(1, storage.bids().findByAuctionId(
                auction.getData().get("auctionId").getAsString()).size());
        assertEquals(1, bidderClient.broadcasts.size());
        assertEquals("BID_UPDATED", bidderClient.broadcasts.get(0).getEventType());

        Response history = handler.handleRequest(request("GET_BID_HISTORY", object(
                "auctionId", auction.getData().get("auctionId").getAsString())), bidderClient);
        assertTrue(history.isSuccess(), history.getMessage());
        assertEquals(1, history.getData().getAsJsonArray("bids").size());
        assertTrue(history.getData().getAsJsonArray("bids").get(0).getAsJsonObject()
                .get("isYourBid").getAsBoolean());
    }

    @Test
    void profileCanBeUpdatedAndPasswordChangedForTheAuthenticatedUser() {
        Response registered = handler.handleRequest(request("REGISTER", object(
                "username", "buyerprofile",
                "password", "BuyerPass123",
                "email", "buyer@example.com",
                "role", "BIDDER")), sellerClient);
        assertTrue(registered.isSuccess(), registered.getMessage());
        Response login = handler.handleRequest(request("LOGIN", object(
                "username", "buyerprofile", "password", "BuyerPass123")), sellerClient);
        assertTrue(login.isSuccess(), login.getMessage());

        Response updated = handler.handleRequest(request("UPDATE_PROFILE", object(
                "username", "buyerprofile2", "email", "buyer2@example.com")), sellerClient);
        assertTrue(updated.isSuccess(), updated.getMessage());
        assertEquals("buyerprofile2", updated.getData().get("username").getAsString());
        assertEquals("buyer2@example.com", storage.users().findByUsername("buyerprofile2")
                .orElseThrow().getEmail());

        Response changed = handler.handleRequest(request("CHANGE_PASSWORD", object(
                "currentPassword", "BuyerPass123", "newPassword", "BuyerPass456")), sellerClient);
        assertTrue(changed.isSuccess(), changed.getMessage());
        TestClientHandler newLoginClient = new TestClientHandler();
        Response newLogin = handler.handleRequest(request("LOGIN", object(
                "username", "buyerprofile2", "password", "BuyerPass456")), newLoginClient);
        assertTrue(newLogin.isSuccess(), newLogin.getMessage());
    }

    @Test
    void administratorCanListUsersCancelUpcomingAuctionsAndDeleteUsers() {
        registerAndLoginSeller();
        String sellerId = storage.users().findByUsername("seller03").orElseThrow().getId();
        Response product = handler.handleRequest(request("CREATE_PRODUCT", object(
                "type", "ART", "name", "Admin-managed painting", "description", "Artwork",
                "startingPrice", "250", "artist", "Artist", "creationYear", 2020)), sellerClient);
        assertTrue(product.isSuccess(), product.getMessage());
        Response auction = handler.handleRequest(request("CREATE_AUCTION", object(
                "itemId", product.getData().get("itemId").getAsString(),
                "startTime", NOW.plusSeconds(60).toString(),
                "endTime", NOW.plusSeconds(600).toString(),
                "minBidStep", "5")), sellerClient);
        assertTrue(auction.isSuccess(), auction.getMessage());

        PasswordHasher hasher = new PasswordHasher();
        Admin admin = new Admin("rootadmin", hasher.hashPassword("AdminPass123"), "admin@example.com");
        storage.users().save(admin);
        TestClientHandler adminClient = new TestClientHandler();
        Response adminLogin = handler.handleRequest(request("LOGIN", object(
                "username", "rootadmin", "password", "AdminPass123")), adminClient);
        assertTrue(adminLogin.isSuccess(), adminLogin.getMessage());

        Response listedUsers = handler.handleRequest(request("GET_USERS", new JsonObject()), adminClient);
        assertTrue(listedUsers.isSuccess(), listedUsers.getMessage());
        assertTrue(listedUsers.getData().getAsJsonArray("users").size() >= 2);

        Response canceled = handler.handleRequest(request("ADMIN_CANCEL_AUCTION", object(
                "auctionId", auction.getData().get("auctionId").getAsString())), adminClient);
        assertTrue(canceled.isSuccess(), canceled.getMessage());
        assertEquals("CANCELED", canceled.getData().get("status").getAsString());

        Response protectedSellerDelete = handler.handleRequest(request("DELETE_USER", object("userId", sellerId)), adminClient);
        assertFalse(protectedSellerDelete.isSuccess());
        assertTrue(storage.users().findById(sellerId).isPresent());

        TestClientHandler bidderClient = new TestClientHandler();
        assertTrue(handler.handleRequest(request("REGISTER", object(
                "username", "removablebidder", "password", "password123",
                "email", "removable@example.com", "role", "BIDDER")), bidderClient).isSuccess());
        String bidderId = storage.users().findByUsername("removablebidder").orElseThrow().getId();
        Response deleted = handler.handleRequest(request("DELETE_USER", object("userId", bidderId)), adminClient);
        assertTrue(deleted.isSuccess(), deleted.getMessage());
        assertTrue(storage.users().findById(bidderId).isEmpty());
    }

    @Test
    void administratorCanDeleteAnUnlistedProductOnly() {
        registerAndLoginSeller();
        Response product = handler.handleRequest(request("CREATE_PRODUCT", object(
                "type", "ELECTRONICS", "name", "Spare monitor", "description", "Unused monitor",
                "startingPrice", "300", "brand", "Example", "warrantyMonths", 12)), sellerClient);
        assertTrue(product.isSuccess(), product.getMessage());

        PasswordHasher hasher = new PasswordHasher();
        Admin admin = new Admin("rootadmin2", hasher.hashPassword("AdminPass123"), "admin2@example.com");
        storage.users().save(admin);
        TestClientHandler adminClient = new TestClientHandler();
        assertTrue(handler.handleRequest(request("LOGIN", object(
                "username", "rootadmin2", "password", "AdminPass123")), adminClient).isSuccess());

        Response deleted = handler.handleRequest(request("ADMIN_DELETE_PRODUCT", object(
                "itemId", product.getData().get("itemId").getAsString())), adminClient);
        assertTrue(deleted.isSuccess(), deleted.getMessage());
        assertTrue(storage.items().findById(product.getData().get("itemId").getAsString()).isEmpty());
    }

    @Test
    void administrativeCommandsRejectNonAdministratorSessions() {
        registerAndLoginSeller();
        Response users = handler.handleRequest(request("GET_USERS", new JsonObject()), sellerClient);
        Response productDelete = handler.handleRequest(request("ADMIN_DELETE_PRODUCT", object("itemId", "missing")), sellerClient);
        Response auctionCancel = handler.handleRequest(request("ADMIN_CANCEL_AUCTION", object("auctionId", "missing")), sellerClient);
        Response userDelete = handler.handleRequest(request("DELETE_USER", object("userId", "missing")), sellerClient);

        assertFalse(users.isSuccess());
        assertFalse(productDelete.isSuccess());
        assertFalse(auctionCancel.isSuccess());
        assertFalse(userDelete.isSuccess());
    }

    @Test
    void invalidCommandsAndUnauthenticatedProductRequestsAreRejected() {
        Response unknown = handler.handleRequest(request("NOT_A_COMMAND", new JsonObject()), sellerClient);
        Response unauthenticated = handler.handleRequest(request("CREATE_PRODUCT", object(
                "type", "ART", "name", "Painting", "description", "Description",
                "startingPrice", "1", "artist", "Artist", "creationYear", 2020)), sellerClient);

        assertFalse(unknown.isSuccess());
        assertFalse(unauthenticated.isSuccess());
    }

    private void registerAndLoginSeller() {
        Response registered = handler.handleRequest(request("REGISTER", object(
                "username", "seller03",
                "password", "password123",
                "email", "seller3@example.com",
                "role", "SELLER",
                "shopName", "Third Shop")), sellerClient);
        assertTrue(registered.isSuccess(), registered.getMessage());
        Response login = handler.handleRequest(request("LOGIN", object(
                "username", "seller03", "password", "password123")), sellerClient);
        assertTrue(login.isSuccess(), login.getMessage());
    }

    private AuctionRequestHandler createHandler(UserManager userManager) {
        ProductService productService = new ProductService(
                storage.items(), storage.users(), storage.auctions());
        BidService bidService = new BidService(storage.auctions(), storage.bids(),
                new AuctionLockManager(), new AuctionEventPublisher(), Clock.fixed(NOW, ZoneOffset.UTC));
        return new AuctionRequestHandler(productService, userManager, storage.users(),
                new PasswordHasher(), storage.auctions(), bidService,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Request request(String command, JsonObject data) {
        return new Request(command, command, data);
    }

    private static JsonObject object(Object... values) {
        JsonObject data = new JsonObject();
        for (int i = 0; i < values.length; i += 2) {
            Object value = values[i + 1];
            if (value instanceof Number number) {
                data.addProperty((String) values[i], number);
            } else {
                data.addProperty((String) values[i], value.toString());
            }
        }
        return data;
    }

    private static final class TestClientHandler extends ClientHandler {
        private final List<Response> broadcasts = new ArrayList<>();

        private TestClientHandler() {
            super(null, new ClientManager(), null);
        }

        @Override
        public void broadcast(Response response) {
            broadcasts.add(response);
        }
    }
}
