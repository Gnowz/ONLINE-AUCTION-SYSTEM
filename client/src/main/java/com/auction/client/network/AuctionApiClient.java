package com.auction.client.network;

import com.auction.common.protocol.CommandType;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Non-blocking async client adapter over {@link SocketClient} with multi-listener event
 * subscriptions, connection-state notifications, and explicit reconnection without silent
 * local-server fallback or duplicate request replay.
 */
public final class AuctionApiClient implements AutoCloseable {
    private final String host;
    private final int port;
    private final List<Consumer<Response>> eventListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<Boolean>> connectionListeners = new CopyOnWriteArrayList<>();
    private final AtomicInteger threadSeq = new AtomicInteger();
    private final ExecutorService ioExecutor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "auction-api-io-" + threadSeq.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });
    private final Object connectionLock = new Object();
    private volatile SocketClient socketClient;
    private volatile boolean connected;
    private volatile boolean closed;

    public AuctionApiClient(String host, int port, Consumer<Response> eventListener) {
        this.host = Objects.requireNonNull(host, "host");
        this.port = port;
        if (eventListener != null) {
            this.eventListeners.add(eventListener);
        }
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public Runnable subscribeEvents(Consumer<Response> listener) {
        Objects.requireNonNull(listener, "listener");
        eventListeners.add(listener);
        return () -> eventListeners.remove(listener);
    }

    public Runnable subscribeConnectionState(Consumer<Boolean> listener) {
        Objects.requireNonNull(listener, "listener");
        connectionListeners.add(listener);
        return () -> connectionListeners.remove(listener);
    }

    public CompletableFuture<Void> connectAsync() {
        return CompletableFuture.runAsync(this::connectIfNeeded, ioExecutor);
    }

    public CompletableFuture<Void> reconnectAsync() {
        return CompletableFuture.runAsync(() -> {
            invalidateConnection(false);
            connectIfNeeded();
        }, ioExecutor);
    }

    public CompletableFuture<Response> send(String command, JsonObject data) {
        Request request = createRequest(command, data == null ? new JsonObject() : data);
        return sendRequest(request);
    }

    public CompletableFuture<Response> sendRequest(Request request) {
        Objects.requireNonNull(request, "request");
        return CompletableFuture.supplyAsync(() -> {
            SocketClient active = socketClient;
            if (!connected || active == null || !active.isConnected()) {
                throw new CompletionException(new IOException(
                        "Disconnected from auction server (" + host + ":" + port + "). Please reconnect."));
            }
            try {
                return active.sendRequest(request);
            } catch (IOException | InterruptedException | TimeoutException exception) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                if (exception instanceof IOException || exception instanceof TimeoutException) {
                    invalidateConnection(true);
                }
                throw new CompletionException(exception);
            }
        }, ioExecutor);
    }

    private void connectIfNeeded() {
        if (closed) {
            throw new CompletionException(new IOException("API client is closed."));
        }
        SocketClient current = socketClient;
        if (connected && current != null && current.isConnected()) {
            return;
        }
        synchronized (connectionLock) {
            current = socketClient;
            if (connected && current != null && current.isConnected()) {
                return;
            }
            if (current != null) {
                current.close();
            }
            connected = false;
            SocketClient candidate = new SocketClient(
                    host,
                    port,
                    this::dispatchEvent,
                    () -> invalidateConnection(true),
                    5_000,
                    15_000L,
                    12_000L
            );
            try {
                candidate.connect();
                socketClient = candidate;
                connected = true;
            } catch (IOException exception) {
                candidate.close();
                notifyConnectionState(false);
                throw new CompletionException("Cannot connect to auction server at "
                        + host + ":" + port + ". " + exception.getMessage(), exception);
            }
        }
        notifyConnectionState(true);
    }

    private void dispatchEvent(Response response) {
        for (Consumer<Response> listener : eventListeners) {
            try {
                listener.accept(response);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void notifyConnectionState(boolean isNowConnected) {
        for (Consumer<Boolean> listener : connectionListeners) {
            try {
                listener.accept(isNowConnected);
            } catch (RuntimeException ignored) {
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

    private void invalidateConnection(boolean notifyListeners) {
        boolean changed = false;
        synchronized (connectionLock) {
            if (connected || socketClient != null) {
                changed = connected;
                connected = false;
                SocketClient client = socketClient;
                socketClient = null;
                if (client != null) {
                    client.close();
                }
            }
        }
        if (changed && notifyListeners && !closed) {
            notifyConnectionState(false);
        }
    }

    public boolean isConnected() {
        SocketClient current = socketClient;
        return connected && current != null && current.isConnected();
    }

    @Override
    public void close() {
        closed = true;
        invalidateConnection(false);
        eventListeners.clear();
        connectionListeners.clear();
        ioExecutor.shutdownNow();
        try {
            ioExecutor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
