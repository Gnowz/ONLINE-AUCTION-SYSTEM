package com.auction.server.network;

import com.auction.common.protocol.Response;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Lưu các kết nối hiện tại và gửi thông báo đến nhiều Client. */
public class ClientManager {
    private final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();

    public void addClient(ClientHandler clientHandler) {
        clients.add(clientHandler);
    }

    public void removeClient(ClientHandler clientHandler) {
        clients.remove(clientHandler);
    }

    public void broadcast(Response response) {
        for (ClientHandler clientHandler : clients) {
            clientHandler.sendResponse(response);
        }
    }

    public int getClientCount() {
        return clients.size();
    }
}
