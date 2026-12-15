package com.auction.server;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.service.BidService;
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
