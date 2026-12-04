package com.auction.server.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DemoRequestHandlerTest {
    @Test
    void positiveBidIsAcceptedAndBroadcast() {
        DemoRequestHandler requestHandler = new DemoRequestHandler();
        RecordingClientHandler clientHandler = new RecordingClientHandler();
        JsonObject data = new JsonObject();
        data.addProperty("amount", 500.0);
        Request request = new Request("request-1", "PLACE_BID", data);

        Response response = requestHandler.handleRequest(request, clientHandler);

        assertTrue(response.isSuccess());
        assertEquals("request-1", response.getResponseTo());
        assertEquals(1, clientHandler.broadcastMessages.size());
        assertEquals("BID_UPDATED", clientHandler.broadcastMessages.get(0).getEventType());
    }

    @Test
    void nonPositiveBidIsRejected() {
        DemoRequestHandler requestHandler = new DemoRequestHandler();
        JsonObject data = new JsonObject();
        data.addProperty("amount", 0);
        Request request = new Request("request-2", "PLACE_BID", data);

        Response response = requestHandler.handleRequest(request, new RecordingClientHandler());

        assertFalse(response.isSuccess());
        assertEquals("request-2", response.getResponseTo());
    }

    @Test
    void unknownCommandIsRejected() {
        Request request = new Request("request-3", "NOT_A_COMMAND", new JsonObject());

        Response response = new DemoRequestHandler().handleRequest(
                request, new RecordingClientHandler());

        assertFalse(response.isSuccess());
        assertEquals("Unknown command.", response.getMessage());
    }

    private static class RecordingClientHandler extends ClientHandler {
        private final List<Response> broadcastMessages = new ArrayList<>();

        RecordingClientHandler() {
            super((Socket) null, null, null);
        }

        @Override
        public void broadcast(Response response) {
            broadcastMessages.add(response);
        }
    }
}
