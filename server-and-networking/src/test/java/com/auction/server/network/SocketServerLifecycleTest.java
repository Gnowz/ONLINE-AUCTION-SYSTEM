package com.auction.server.network;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocketServerLifecycleTest {
    @Test
    void startsOnBackgroundThreadAndReleasesPortOnClose() throws Exception {
        SocketServer server = new SocketServer(0, (request, client) -> null);
        int port;
        try {
            port = server.startAsync().get(3, TimeUnit.SECONDS);
            assertTrue(port > 0, "The OS should assign an ephemeral TCP port.");
            assertTrue(server.isRunning());
        } finally {
            server.close();
        }
        try (ServerSocket probe = new ServerSocket(port)) {
            assertTrue(probe.isBound(), "The server port should be released after close().");
        }
    }

    @Test
    void closingBeforeAsyncStartupPreventsLateBind() throws Exception {
        try (ServerSocket reservation = new ServerSocket(0)) {
            int port = reservation.getLocalPort();
            SocketServer server = new SocketServer(port, (request, client) -> null);
            server.close();
            assertThrows(ExecutionException.class,
                    () -> server.startAsync().get(1, TimeUnit.SECONDS));
            assertTrue(!server.isRunning());
        }
    }

    @Test
    void serverCannotBeStartedTwice() throws Exception {
        SocketServer server = new SocketServer(0, (request, client) -> null);
        try {
            server.startAsync().get(3, TimeUnit.SECONDS);
            assertThrows(IOException.class, server::start);
        } finally {
            server.close();
        }
    }
}
