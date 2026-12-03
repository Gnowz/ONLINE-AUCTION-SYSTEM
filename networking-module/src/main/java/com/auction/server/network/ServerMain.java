package com.auction.server.network;

/** Điểm chạy Server minh họa. */
public class ServerMain {
    public static void main(String[] args) throws Exception {
        SocketServer server = new SocketServer(5000, new DemoRequestHandler());
        server.start();
    }
}
