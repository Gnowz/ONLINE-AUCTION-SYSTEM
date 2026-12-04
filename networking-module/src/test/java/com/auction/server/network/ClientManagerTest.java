package com.auction.server.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.auction.common.protocol.Response;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClientManagerTest {
    @Test
    void tracksClientsAndBroadcastsToEachOne() {
        ClientManager clientManager = new ClientManager();
        RecordingClientHandler firstClient = new RecordingClientHandler();
        RecordingClientHandler secondClient = new RecordingClientHandler();
        Response event = Response.event("BID_UPDATED", "New bid", null);

        clientManager.addClient(firstClient);
        clientManager.addClient(secondClient);
        clientManager.broadcast(event);

        assertEquals(2, clientManager.getClientCount());
        assertEquals(1, firstClient.messages.size());
        assertEquals(1, secondClient.messages.size());
        assertEquals("BID_UPDATED", secondClient.messages.get(0).getEventType());

        clientManager.removeClient(firstClient);
        assertEquals(1, clientManager.getClientCount());
    }

    private static class RecordingClientHandler extends ClientHandler {
        private final List<Response> messages = new ArrayList<>();

        RecordingClientHandler() {
            super((Socket) null, null, null);
        }

        @Override
        public synchronized void sendResponse(Response response) {
            messages.add(response);
        }
    }
}
