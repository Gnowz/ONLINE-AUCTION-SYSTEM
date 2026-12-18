package com.auction.server.network;

import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;

/** Điểm nối để Server chuyển yêu cầu sang phần xử lý nghiệp vụ. */
@FunctionalInterface
public interface RequestHandler {
    Response handleRequest(Request request, ClientHandler clientHandler);

    default void onServerStarted(ClientManager clientManager) {
    }

    default void onClientDisconnected(ClientHandler clientHandler) {
    }
}
