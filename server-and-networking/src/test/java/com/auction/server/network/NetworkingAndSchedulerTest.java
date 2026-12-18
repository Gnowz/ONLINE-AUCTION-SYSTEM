package com.auction.server.network;

import com.auction.auction.config.AntiSnipingPolicy;
import com.auction.common.protocol.JsonCodec;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.auction.server.ServerMain;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class NetworkingAndSchedulerTest {

    @TempDir
    Path tempDir;

    @Test
    void handlesMalformedJsonMultipleClientsBroadcastPrivacyAndAutomaticLifecycleTransitions() throws Exception {
        try (SocketServer server = ServerMain.createSocketServer(
                0, tempDir, AntiSnipingPolicy.ofSeconds(30, 120), Clock.systemUTC())) {
            int port = server.startAsync().get(5, TimeUnit.SECONDS);

            // 1. Malformed JSON on one raw socket must return clean failure without crashing server
            try (Socket raw = new Socket("127.0.0.1", port);
                 BufferedWriter out = new BufferedWriter(new OutputStreamWriter(raw.getOutputStream(), StandardCharsets.UTF_8));
                 BufferedReader in = new BufferedReader(new InputStreamReader(raw.getInputStream(), StandardCharsets.UTF_8))) {
                out.write("{not-valid-json");
                out.newLine();
                out.flush();
                Response errResp = JsonCodec.fromJson(in.readLine(), Response.class);
                assertFalse(errResp.isSuccess());
            }

            // 2. Two real TCP clients connect: Seller schedules an auction starting in 1s and ending in 3s
            List<Response> observerEvents = new CopyOnWriteArrayList<>();
            try (RawJsonClient seller = new RawJsonClient("127.0.0.1", port, null);
                 RawJsonClient bidderA = new RawJsonClient("127.0.0.1", port, observerEvents);
                 RawJsonClient bidderB = new RawJsonClient("127.0.0.1", port, null)) {

                assertTrue(seller.send("REGISTER", json("username", "net_seller", "password", "Password123",
                        "email", "ns@example.com", "role", "SELLER", "shopName", "NetShop")).isSuccess());
                assertTrue(seller.send("LOGIN", json("username", "net_seller", "password", "Password123")).isSuccess());

                assertTrue(bidderA.send("REGISTER", json("username", "net_bidder_a", "password", "Password123",
                        "email", "nba@example.com", "role", "BIDDER")).isSuccess());
                assertTrue(bidderA.send("LOGIN", json("username", "net_bidder_a", "password", "Password123")).isSuccess());

                assertTrue(bidderB.send("REGISTER", json("username", "net_bidder_b", "password", "Password123",
                        "email", "nbb@example.com", "role", "BIDDER")).isSuccess());
                assertTrue(bidderB.send("LOGIN", json("username", "net_bidder_b", "password", "Password123")).isSuccess());

                Response createdItem = seller.send("CREATE_PRODUCT", json(
                        "type", "ELECTRONICS", "name", "Router", "description", "Core router",
                        "startingPrice", "1000000", "brand", "Cisco", "warrantyMonths", 12));
                assertTrue(createdItem.isSuccess());
                String itemId = createdItem.getData().get("itemId").getAsString();

                Instant now = Instant.now();
                Response createdAuction = seller.send("CREATE_AUCTION", json(
                        "itemId", itemId,
                        "startTime", now.plusMillis(700).toString(),
                        "endTime", now.plusMillis(2200).toString(),
                        "minBidStep", "100000"));
                assertTrue(createdAuction.isSuccess());
                String auctionId = createdAuction.getData().get("auctionId").getAsString();
                assertEquals("OPEN", createdAuction.getData().get("status").getAsString());

                // Wait for server-side AuctionLifecycleScheduler to transition OPEN -> RUNNING automatically
                awaitEvent(observerEvents, "AUCTION_UPDATED", 4_000);

                // Bidder A configures private auto-bid ceiling 8,888,888 (even passing forged bidderId which server must ignore!)
                Response setAuto = bidderA.send("SET_AUTO_BID", json(
                        "auctionId", auctionId, "maxAmount", "8888888", "bidderId", "forged-id"));
                assertTrue(setAuto.isSuccess(), setAuto.getMessage());

                // Bidder B cannot see Bidder A's private auto-bid via GET_MY_AUTO_BID, GET_AUCTIONS, or broadcasts
                Response bAutoCheck = bidderB.send("GET_MY_AUTO_BID", json("auctionId", auctionId));
                assertTrue(bAutoCheck.isSuccess());
                assertFalse(bAutoCheck.getData().get("active").getAsBoolean());
                assertFalse(JsonCodec.toJson(bAutoCheck).contains("8888888"));

                Response publicAuctions = bidderB.send("GET_AUCTIONS", new JsonObject());
                assertFalse(JsonCodec.toJson(publicAuctions).contains("8888888"));
                for (Response ev : observerEvents) {
                    assertFalse(JsonCodec.toJson(ev).contains("8888888"),
                            "Broadcast events must never expose private maxAmount.");
                }
            }

            // After all clients close, ClientManager count drops cleanly to 0
            long deadline = System.currentTimeMillis() + 2_000;
            while (server.getClientManager().getClientCount() > 0 && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertEquals(0, server.getClientManager().getClientCount());
        }
    }

    private static void awaitEvent(List<Response> events, String targetEvent, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (events.stream().anyMatch(e -> targetEvent.equals(e.getEventType()))) {
                return;
            }
            Thread.sleep(60);
        }
        fail("Timed out waiting for server push event: " + targetEvent + " (received: "
                + events.stream().map(Response::getEventType).toList() + ")");
    }

    private static JsonObject json(Object... kv) {
        JsonObject obj = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            if (kv[i + 1] instanceof Number n) obj.addProperty((String) kv[i], n);
            else obj.addProperty((String) kv[i], kv[i + 1].toString());
        }
        return obj;
    }

    private static final class RawJsonClient implements AutoCloseable {
        private final Socket socket;
        private final BufferedWriter out;
        private final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<Response>> pending
                = new java.util.concurrent.ConcurrentHashMap<>();

        private RawJsonClient(String host, int port, List<Response> events) throws Exception {
            this.socket = new Socket(host, port);
            this.out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            Thread reader = new Thread(() -> {
                try {
                    String line;
                    while ((line = in.readLine()) != null) {
                        Response r = JsonCodec.fromJson(line, Response.class);
                        if (r != null && r.getResponseTo() != null) {
                            var f = pending.remove(r.getResponseTo());
                            if (f != null) f.complete(r);
                        } else if (r != null && events != null) {
                            events.add(r);
                        }
                    }
                } catch (Exception ignored) {
                }
            });
            reader.setDaemon(true);
            reader.start();
        }

        Response send(String cmd, JsonObject data) throws Exception {
            String reqId = java.util.UUID.randomUUID().toString();
            var future = new java.util.concurrent.CompletableFuture<Response>();
            pending.put(reqId, future);
            synchronized (out) {
                out.write(JsonCodec.toJson(new Request(reqId, cmd, data)));
                out.newLine();
                out.flush();
            }
            return future.get(5, TimeUnit.SECONDS);
        }

        @Override
        public void close() throws Exception {
            socket.close();
        }
    }
}
