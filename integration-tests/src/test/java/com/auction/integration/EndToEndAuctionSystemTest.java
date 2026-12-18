package com.auction.integration;

import com.auction.auction.config.AntiSnipingPolicy;
import com.auction.client.network.AuctionApiClient;
import com.auction.common.model.Auction;
import com.auction.common.protocol.JsonCodec;
import com.auction.common.protocol.Response;
import com.auction.server.ServerMain;
import com.auction.server.network.SocketServer;
import com.auction.storage.StorageContext;
import com.auction.storage.integrity.DataIntegrityChecker;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Genuine cross-module end-to-end integration test simulating one authoritative Host server
 * and multiple separate TCP client connections competing simultaneously with manual bids,
 * private automatic proxy bids, anti-sniping extensions, realtime broadcasts, reconnection,
 * and shared file-backed persistence.
 */
class EndToEndAuctionSystemTest {

    @TempDir
    Path authoritativeHostDataDir;

    @Test
    void multiClientHostAndJoinParticipantsCompeteOnSharedAuthoritativeStateWithProxyAndAntiSniping() throws Exception {
        List<Response> hostSellerEvents = new CopyOnWriteArrayList<>();
        List<Response> joinBidderAEvents = new CopyOnWriteArrayList<>();
        List<Response> joinBidderBEvents = new CopyOnWriteArrayList<>();
        List<Response> joinBidderCEvents = new CopyOnWriteArrayList<>();

        String auctionId;
        String bidderBUserId;
        Instant initialEndTime;

        try (SocketServer hostServer = ServerMain.createSocketServer(
                0, authoritativeHostDataDir, AntiSnipingPolicy.ofSeconds(30, 120), Clock.systemUTC())) {
            int port = hostServer.startAsync().get(5, TimeUnit.SECONDS);

            try (AuctionApiClient hostSellerClient = new AuctionApiClient("127.0.0.1", port, hostSellerEvents::add);
                 AuctionApiClient joinClientA = new AuctionApiClient("127.0.0.1", port, joinBidderAEvents::add);
                 AuctionApiClient joinClientB = new AuctionApiClient("127.0.0.1", port, joinBidderBEvents::add);
                 AuctionApiClient joinClientC = new AuctionApiClient("127.0.0.1", port, joinBidderCEvents::add)) {

                hostSellerClient.connectAsync().get(5, TimeUnit.SECONDS);
                joinClientA.connectAsync().get(5, TimeUnit.SECONDS);
                joinClientB.connectAsync().get(5, TimeUnit.SECONDS);
                joinClientC.connectAsync().get(5, TimeUnit.SECONDS);

                // Authenticate Seller + 3 separate Join Bidder clients
                assertTrue(hostSellerClient.send("REGISTER", json(
                        "username", "host_seller", "password", "StrongPass1!",
                        "email", "seller@hanoi.vn", "role", "SELLER", "shopName", "Phu Dien Antiques")).get().isSuccess());
                assertTrue(hostSellerClient.send("LOGIN", json(
                        "username", "host_seller", "password", "StrongPass1!")).get().isSuccess());

                assertTrue(joinClientA.send("REGISTER", json(
                        "username", "bidder_alpha", "password", "StrongPass1!",
                        "email", "alpha@hanoi.vn", "role", "BIDDER")).get().isSuccess());
                assertTrue(joinClientA.send("LOGIN", json(
                        "username", "bidder_alpha", "password", "StrongPass1!")).get().isSuccess());

                var regB = joinClientB.send("REGISTER", json(
                        "username", "bidder_bravo", "password", "StrongPass1!",
                        "email", "bravo@hanoi.vn", "role", "BIDDER")).get();
                assertTrue(regB.isSuccess());
                bidderBUserId = regB.getData().get("userId").getAsString();
                assertTrue(joinClientB.send("LOGIN", json(
                        "username", "bidder_bravo", "password", "StrongPass1!")).get().isSuccess());

                assertTrue(joinClientC.send("REGISTER", json(
                        "username", "bidder_charlie", "password", "StrongPass1!",
                        "email", "charlie@hanoi.vn", "role", "BIDDER")).get().isSuccess());
                assertTrue(joinClientC.send("LOGIN", json(
                        "username", "bidder_charlie", "password", "StrongPass1!")).get().isSuccess());

                // Host Seller creates product & schedules auction ending in 20 seconds (within 30s anti-sniping window!)
                Response prodResp = hostSellerClient.send("CREATE_PRODUCT", json(
                        "type", "VEHICLE", "name", "Vintage Vespa Sprint",
                        "description", "Restored 1972 classic scooter",
                        "startingPrice", "1000000", "brand", "Piaggio",
                        "manufactureYear", 1972, "mileageKm", 18500)).get();
                assertTrue(prodResp.isSuccess());

                Instant now = Instant.now();
                initialEndTime = now.plusSeconds(20);
                Response aucResp = hostSellerClient.send("CREATE_AUCTION", json(
                        "itemId", prodResp.getData().get("itemId").getAsString(),
                        "startTime", now.plusMillis(100).toString(),
                        "endTime", initialEndTime.toString(),
                        "minBidStep", "100000")).get();
                assertTrue(aucResp.isSuccess(), aucResp.getMessage());
                auctionId = aucResp.getData().get("auctionId").getAsString();
                Thread.sleep(250);

                // Simultaneous multi-client competition:
                // - Client A configures Auto-Bid max 5,000,000 VND
                // - Client B configures Auto-Bid max 7,000,000 VND
                // - Client C fires 15 concurrent manual bids from 1,200,000 to 4,000,000 VND
                ExecutorService executor = Executors.newFixedThreadPool(10);
                CountDownLatch startGate = new CountDownLatch(1);
                List<Future<Response>> calls = new ArrayList<>();

                calls.add(executor.submit(() -> {
                    startGate.await();
                    return joinClientA.send("SET_AUTO_BID", json(
                            "auctionId", auctionId, "maxAmount", "5000000")).get(5, TimeUnit.SECONDS);
                }));
                calls.add(executor.submit(() -> {
                    startGate.await();
                    return joinClientB.send("SET_AUTO_BID", json(
                            "auctionId", auctionId, "maxAmount", "7000000")).get(5, TimeUnit.SECONDS);
                }));
                for (int i = 0; i < 15; i++) {
                    final long manualAmt = 1_200_000L + i * 200_000L; // up to 4,000,000
                    calls.add(executor.submit(() -> {
                        startGate.await();
                        return joinClientC.send("PLACE_BID", json(
                                "auctionId", auctionId, "amount", String.valueOf(manualAmt))).get(5, TimeUnit.SECONDS);
                    }));
                }

                startGate.countDown();
                for (Future<Response> f : calls) {
                    assertNotNull(f.get(10, TimeUnit.SECONDS));
                }
                executor.shutdown();

                // Verify Client A and Client C both observe the EXACT same authoritative auction state!
                JsonObject stateSeenByA = fetchAuctionById(joinClientA, auctionId);
                JsonObject stateSeenByB = fetchAuctionById(joinClientB, auctionId);
                JsonObject stateSeenByC = fetchAuctionById(joinClientC, auctionId);

                assertEquals(bidderBUserId, stateSeenByA.get("leadingBidderId").getAsString(),
                        "Bidder B (7M max) must hold the authoritative lead.");
                assertEquals(stateSeenByA.get("currentPrice").getAsString(),
                        stateSeenByC.get("currentPrice").getAsString(),
                        "All separate TCP clients must observe identical authoritative price.");
                assertEquals("5100000", stateSeenByB.get("currentPrice").getAsString(),
                        "Highest auto-bidder (7M) beating second-highest (5M) with 100k increment must stand at 5,100,000 VND.");

                Instant extendedEnd = Instant.parse(stateSeenByA.get("endTime").getAsString());
                assertTrue(extendedEnd.isAfter(initialEndTime),
                        "Anti-sniping must have extended the authoritative end time.");

                // Verify reconnection recovery: Client C reconnects, re-logins, and fetches fresh authoritative state
                joinClientC.reconnectAsync().get(5, TimeUnit.SECONDS);
                assertTrue(joinClientC.send("LOGIN", json(
                        "username", "bidder_charlie", "password", "StrongPass1!")).get().isSuccess());
                JsonObject stateAfterReconnect = fetchAuctionById(joinClientC, auctionId);
                assertEquals("5100000", stateAfterReconnect.get("currentPrice").getAsString());

                // Verify all connected participants received realtime broadcasts and NO private ceiling leaked
                assertTrue(joinBidderAEvents.stream().anyMatch(e -> "AUCTION_EXTENDED".equals(e.getEventType())));
                for (List<Response> stream : List.of(hostSellerEvents, joinBidderAEvents, joinBidderBEvents, joinBidderCEvents)) {
                    for (Response event : stream) {
                        String raw = JsonCodec.toJson(event);
                        assertFalse(raw.contains("7000000"), "Private max 7,000,000 must never appear in broadcasts.");
                    }
                }
            }
        }

        // Verify persisted authoritative files pass DataIntegrityChecker after Host server stops
        StorageContext reopenedStorage = new StorageContext(authoritativeHostDataDir);
        Auction persisted = reopenedStorage.auctions().findById(auctionId).orElseThrow();
        assertEquals(bidderBUserId, persisted.getLeadingBidderId());
        assertEquals(0, new BigDecimal("5100000").compareTo(persisted.getCurrentPrice()));
        assertTrue(persisted.getEndTime().isAfter(initialEndTime));

        DataIntegrityChecker checker = new DataIntegrityChecker(
                reopenedStorage.auctions(), reopenedStorage.bids(), reopenedStorage.autoBids());
        assertTrue(checker.check().isEmpty(), "Persisted auction, bid, and auto-bid records must have zero integrity issues.");
    }

    private static JsonObject fetchAuctionById(AuctionApiClient client, String auctionId) throws Exception {
        Response r = client.send("GET_AUCTIONS", new JsonObject()).get(5, TimeUnit.SECONDS);
        assertTrue(r.isSuccess());
        JsonArray arr = r.getData().getAsJsonArray("auctions");
        for (int i = 0; i < arr.size(); i++) {
            JsonObject obj = arr.get(i).getAsJsonObject();
            if (auctionId.equals(obj.get("auctionId").getAsString())) {
                return obj;
            }
        }
        throw new AssertionError("Auction not found: " + auctionId);
    }

    private static JsonObject json(Object... kv) {
        JsonObject obj = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] instanceof Number n) obj.addProperty((String) kv[i], n);
            else obj.addProperty((String) kv[i], kv[i + 1].toString());
        }
        return obj;
    }
}
