package com.auction.server.session;

import com.auction.common.model.User;
import com.auction.server.network.ClientHandler;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Maintains an isolated authentication session for each TCP client. */
public final class SessionManager {
    private final ConcurrentMap<ClientHandler, ClientSession> sessions = new ConcurrentHashMap<>();

    public ClientSession openSession(ClientHandler client) {
        if (client == null) throw new IllegalArgumentException("Client must not be null.");
        return sessions.computeIfAbsent(client, ignored -> new ClientSession());
    }
    public ClientSession getSession(ClientHandler client) { return sessions.get(client); }
    public void authenticate(ClientHandler client, User user) { openSession(client).authenticate(user); }
    public void logout(ClientHandler client) {
        ClientSession session = sessions.get(client);
        if (session != null) session.logout();
    }
    public void closeSession(ClientHandler client) { sessions.remove(client); }
    public int getSessionCount() { return sessions.size(); }
}
