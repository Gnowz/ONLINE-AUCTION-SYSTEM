package com.auction.server.network;

import com.auction.common.protocol.Response;
import com.auction.server.session.SessionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Lưu các kết nối hiện tại và gửi thông báo đến nhiều Client một cách an toàn. */
public class ClientManager {
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();
    private final SessionManager sessionManager = new SessionManager();

    public void addClient(ClientHandler clientHandler) {
        if (clientHandler == null) {
            return;
        }
        clients.add(clientHandler);
        sessionManager.openSession(clientHandler);
    }

    public void removeClient(ClientHandler clientHandler) {
        if (clientHandler == null) {
            return;
        }
        clients.remove(clientHandler);
        sessionManager.closeSession(clientHandler);
    }

    public void broadcast(Response response) {
        if (response == null) {
            return;
        }
        List<ClientHandler> snapshot = new ArrayList<>(clients);
        for (ClientHandler clientHandler : snapshot) {
            try {
                clientHandler.sendResponse(response);
            } catch (RuntimeException ignored) {
                // Isolate individual client failure so other participants continue unaffected.
            }
        }
    }

    public SessionManager getSessionManager() {
        return sessionManager;
    }

    public int getClientCount() {
        return clients.size();
    }

    public void closeAll() {
        List<ClientHandler> snapshot = new ArrayList<>(clients);
        clients.clear();
        for (ClientHandler client : snapshot) {
            sessionManager.closeSession(client);
            client.close();
        }
    }
}
