package com.auction.server.network;

/** Compatibility entry point. The production composition root lives in com.auction.server.ServerMain. */
public final class ServerMain {
    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        com.auction.server.ServerMain.main(args);
    }
}
