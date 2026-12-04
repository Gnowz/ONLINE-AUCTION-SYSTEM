package com.auction.server.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.auction.client.network.SocketClient;
import com.auction.common.protocol.CommandType;
import com.auction.common.protocol.JsonCodec;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SocketCommunicationTest {
    private SocketServer server;
    private Thread serverThread;
    private SocketClient firstClient;
    private SocketClient secondClient;
    private final AtomicReference<IOException> serverError = new AtomicReference<>();

    @BeforeEach
    void startServer() throws Exception {
        int port;
        try (ServerSocket temporarySocket = new ServerSocket(0)) {
            port = temporarySocket.getLocalPort();
        }

        server = new SocketServer(port, new DemoRequestHandler());
        serverThread = new Thread(() -> {
            try {
                server.start();
            } catch (IOException exception) {
                serverError.set(exception);
            }
        });
        serverThread.start();
        waitForServer();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (firstClient != null) {
            firstClient.close();
        }
        if (secondClient != null) {
            secondClient.close();
        }
        if (server != null) {
            server.close();
        }
        if (serverThread != null) {
            serverThread.join(2000);
        }
    }

    @Test
    void clientsExchangeRequestsAndReceiveBidNotifications() throws Exception {
        BlockingQueue<Response> firstMessages = new LinkedBlockingQueue<>();
        BlockingQueue<Response> secondMessages = new LinkedBlockingQueue<>();
        firstClient = new SocketClient("localhost", server.getLocalPort(), firstMessages::add);
        secondClient = new SocketClient("localhost", server.getLocalPort(), secondMessages::add);
        firstClient.connect();
        secondClient.connect();
        waitForClientCount(2);

        JsonObject data = new JsonObject();
        data.addProperty("amount", 750.0);
        Response response = firstClient.sendRequest(Request.create(CommandType.PLACE_BID, data));

        assertTrue(response.isSuccess());
        assertEquals(750.0, response.getData().get("amount").getAsDouble());
        assertEquals("BID_UPDATED", firstMessages.poll(2, TimeUnit.SECONDS).getEventType());
        assertEquals("BID_UPDATED", secondMessages.poll(2, TimeUnit.SECONDS).getEventType());
        assertEquals(2, server.getClientManager().getClientCount());
    }

    @Test
    void serverReturnsAnErrorForInvalidJson() throws Exception {
        try (Socket socket = new Socket("localhost", server.getLocalPort());
             BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                     socket.getOutputStream(), StandardCharsets.UTF_8));
             BufferedReader reader = new BufferedReader(new InputStreamReader(
                     socket.getInputStream(), StandardCharsets.UTF_8))) {
            writer.write("not-json");
            writer.newLine();
            writer.flush();

            Response response = JsonCodec.fromJson(reader.readLine(), Response.class);
            assertNotNull(response);
            assertFalse(response.isSuccess());
            assertEquals("Request is not valid JSON.", response.getMessage());
        }
    }

    private void waitForServer() throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (server.getLocalPort() < 0 && System.nanoTime() < deadline) {
            if (serverError.get() != null) {
                throw serverError.get();
            }
            Thread.sleep(10);
        }
        assertTrue(server.getLocalPort() > 0, "Server did not start");
    }

    private void waitForClientCount(int expectedCount) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (server.getClientManager().getClientCount() < expectedCount
                && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(expectedCount, server.getClientManager().getClientCount());
    }
}
