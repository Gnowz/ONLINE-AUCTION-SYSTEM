package com.auction.client.network;

import com.auction.common.protocol.CommandType;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/** Async adapter over the project's existing newline-delimited TCP SocketClient. */
public final class AuctionApiClient implements AutoCloseable {
    private final String host;
    private final int port;
    private final Consumer<Response> eventListener;
    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "auction-api-io");
        thread.setDaemon(true);
        return thread;
    });
    private volatile SocketClient socketClient;
    private volatile boolean connected;
    private final Object connectionLock = new Object();

    public AuctionApiClient(String host, int port, Consumer<Response> eventListener) {
        this.host = host;
        this.port = port;
        this.eventListener = eventListener;
    }

    public CompletableFuture<Void> connectAsync() {
        return CompletableFuture.runAsync(this::ensureConnected, ioExecutor);
    }

    public CompletableFuture<Response> send(String command, JsonObject data) {
        return CompletableFuture.supplyAsync(() -> {
            ensureConnected();
            Request request = createRequest(command, data == null ? new JsonObject() : data);
            try {
                return socketClient.sendRequest(request);
            } catch (IOException | InterruptedException | TimeoutException exception) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                if (exception instanceof IOException || exception instanceof TimeoutException) {
                    invalidateConnection();
                }
                throw new CompletionException(exception);
            }
        }, ioExecutor);
    }

    private void ensureConnected() {
        SocketClient current = socketClient;
        if (connected && current != null && current.isConnected()) {
            return;
        }
        synchronized (connectionLock) {
            current = socketClient;
            if (connected && current != null && current.isConnected()) {
                return;
            }
            if (current != null) current.close();
            connected = false;
            SocketClient candidate = new SocketClient(host, port, response -> {
                if (eventListener != null) {
                    eventListener.accept(response);
                }
            });
            try {
                candidate.connect();
                socketClient = candidate;
                connected = true;
            } catch (IOException exception) {
                candidate.close();
                throw new CompletionException("Cannot connect to auction server at "
                        + host + ":" + port + ". " + exception.getMessage(), exception);
            }
        }
    }

    private Request createRequest(String command, JsonObject data) {
        try {
            return Request.create(CommandType.valueOf(command), data);
        } catch (IllegalArgumentException unknownCommand) {
            throw new IllegalArgumentException("Unsupported auction command: " + command, unknownCommand);
        }
    }

    private void invalidateConnection() {
        synchronized (connectionLock) {
            connected = false;
            SocketClient client = socketClient;
            socketClient = null;
            if (client != null) client.close();
        }
    }

    public boolean isConnected() {
        SocketClient current = socketClient;
        return connected && current != null && current.isConnected();
    }

    @Override
    public void close() {
        invalidateConnection();
        ioExecutor.shutdownNow();
        try {
            ioExecutor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
