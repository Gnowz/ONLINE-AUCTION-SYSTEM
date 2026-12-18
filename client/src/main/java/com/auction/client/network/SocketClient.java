package com.auction.client.network;

import com.auction.common.protocol.JsonCodec;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Client TCP gửi yêu cầu và nhận phản hồi/thông báo từ Server. */
public class SocketClient implements AutoCloseable {
    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 5_000;
    private static final long DEFAULT_RESPONSE_TIMEOUT_MS = 15_000L;
    private static final long DEFAULT_HEARTBEAT_INTERVAL_MS = 12_000L;

    private final String host;
    private final int port;
    private final MessageListener messageListener;
    private final Runnable disconnectListener;
    private final int connectTimeoutMs;
    private final long responseTimeoutMs;
    private final long heartbeatIntervalMs;
    private final ConcurrentHashMap<String, CompletableFuture<Response>> pendingRequests
            = new ConcurrentHashMap<>();
    private final Object writeLock = new Object();

    private volatile Socket socket;
    private volatile BufferedWriter writer;
    private volatile boolean connected;
    private volatile ScheduledExecutorService heartbeatExecutor;

    public SocketClient(String host, int port, MessageListener messageListener) {
        this(host, port, messageListener, null,
                DEFAULT_CONNECT_TIMEOUT_MS, DEFAULT_RESPONSE_TIMEOUT_MS, DEFAULT_HEARTBEAT_INTERVAL_MS);
    }

    public SocketClient(String host, int port, MessageListener messageListener,
                        Runnable disconnectListener, int connectTimeoutMs,
                        long responseTimeoutMs, long heartbeatIntervalMs) {
        this.host = host;
        this.port = port;
        this.messageListener = messageListener;
        this.disconnectListener = disconnectListener;
        this.connectTimeoutMs = Math.max(250, connectTimeoutMs);
        this.responseTimeoutMs = Math.max(250L, responseTimeoutMs);
        this.heartbeatIntervalMs = Math.max(250L, heartbeatIntervalMs);
    }

    public synchronized void connect() throws IOException {
        if (socket != null && !socket.isClosed()) {
            throw new IOException("Client is already connected.");
        }
        Socket newSocket = new Socket();
        socket = newSocket;
        try {
            newSocket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            newSocket.setKeepAlive(true);
            newSocket.setTcpNoDelay(true);
            writer = new BufferedWriter(new OutputStreamWriter(
                    newSocket.getOutputStream(), StandardCharsets.UTF_8));
            connected = true;

            Thread readerThread = new Thread(() -> readMessages(newSocket), "auction-client-reader");
            readerThread.setDaemon(true);
            readerThread.start();
            startHeartbeat();
        } catch (IOException exception) {
            socket = null;
            writer = null;
            connected = false;
            try {
                newSocket.close();
            } catch (IOException closeError) {
                exception.addSuppressed(closeError);
            }
            throw exception;
        }
    }

    public Response sendRequest(Request request)
            throws IOException, InterruptedException, TimeoutException {
        if (request == null || request.getRequestId() == null) {
            throw new IllegalArgumentException("Request and requestId are required.");
        }
        CompletableFuture<Response> responseFuture = new CompletableFuture<>();
        pendingRequests.put(request.getRequestId(), responseFuture);

        try {
            String serialized = JsonCodec.toJson(request);
            synchronized (writeLock) {
                Socket currentSocket = socket;
                BufferedWriter currentWriter = writer;
                if (!connected || currentSocket == null || currentSocket.isClosed() || currentWriter == null) {
                    throw new IOException("Client is not connected.");
                }
                currentWriter.write(serialized);
                currentWriter.newLine();
                currentWriter.flush();
            }
            return responseFuture.get(responseTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            throw new IOException("Could not receive a response from the server.", exception);
        } finally {
            pendingRequests.remove(request.getRequestId());
        }
    }

    private void startHeartbeat() {
        ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "auction-client-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        heartbeatExecutor = heartbeat;
        heartbeat.scheduleWithFixedDelay(() -> {
            if (!isConnected()) {
                return;
            }
            try {
                Request ping = new Request(UUID.randomUUID().toString(), "PING", null);
                Response pong = sendRequest(ping);
                if (pong == null || !pong.isSuccess()) {
                    throw new IOException("Server heartbeat was rejected.");
                }
            } catch (IOException | InterruptedException | TimeoutException failure) {
                if (failure instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                handleUnexpectedDisconnect(new IOException("Connection heartbeat failed.", failure));
            }
        }, heartbeatIntervalMs, heartbeatIntervalMs, TimeUnit.MILLISECONDS);
    }

    private void readMessages(Socket readerSocket) {
        IOException terminalError = new IOException("Auction server closed the TCP connection.");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                readerSocket.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    Response response = JsonCodec.fromJson(line, Response.class);
                    if (response == null) {
                        continue;
                    }

                    CompletableFuture<Response> responseFuture = response.getResponseTo() == null
                            ? null : pendingRequests.remove(response.getResponseTo());
                    if (responseFuture != null) {
                        responseFuture.complete(response);
                    } else if (messageListener != null) {
                        try {
                            messageListener.onMessage(response);
                        } catch (RuntimeException listenerError) {
                            System.err.println("Client message listener failed: " + listenerError.getMessage());
                        }
                    }
                } catch (RuntimeException malformedJson) {
                    System.err.println("Server sent invalid JSON: " + malformedJson.getMessage());
                }
            }
        } catch (IOException exception) {
            terminalError = exception;
        } finally {
            boolean wasActive = cleanupIfCurrentSocket(readerSocket, terminalError);
            try {
                readerSocket.close();
            } catch (IOException ignored) {
            }
            if (wasActive && disconnectListener != null) {
                try {
                    disconnectListener.run();
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    private void handleUnexpectedDisconnect(IOException cause) {
        Socket current = socket;
        boolean wasActive = cleanupIfCurrentSocket(current, cause);
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
            }
        }
        if (wasActive && disconnectListener != null) {
            try {
                disconnectListener.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private boolean cleanupIfCurrentSocket(Socket targetSocket, IOException error) {
        boolean ownsCurrentConnection;
        synchronized (this) {
            ownsCurrentConnection = targetSocket != null && socket == targetSocket;
            if (ownsCurrentConnection) {
                connected = false;
                writer = null;
                socket = null;
            }
        }
        if (ownsCurrentConnection) {
            ScheduledExecutorService heartbeat = heartbeatExecutor;
            heartbeatExecutor = null;
            if (heartbeat != null) {
                heartbeat.shutdownNow();
            }
            for (CompletableFuture<Response> responseFuture : pendingRequests.values()) {
                responseFuture.completeExceptionally(error);
            }
            pendingRequests.clear();
        }
        return ownsCurrentConnection;
    }

    public boolean isConnected() {
        Socket current = socket;
        return connected && current != null && !current.isClosed() && current.isConnected();
    }

    @Override
    public synchronized void close() {
        connected = false;
        IOException closed = new IOException("Client connection was closed.");
        for (CompletableFuture<Response> future : pendingRequests.values()) {
            future.completeExceptionally(closed);
        }
        pendingRequests.clear();
        ScheduledExecutorService heartbeat = heartbeatExecutor;
        heartbeatExecutor = null;
        if (heartbeat != null) {
            heartbeat.shutdownNow();
        }
        Socket current = socket;
        socket = null;
        writer = null;
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
            }
        }
    }
}
