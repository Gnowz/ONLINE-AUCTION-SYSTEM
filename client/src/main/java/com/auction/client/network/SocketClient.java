package com.auction.client.network;

import com.auction.common.protocol.JsonCodec;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.google.gson.JsonParseException;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Client TCP gửi yêu cầu và nhận phản hồi/thông báo từ Server. */
public class SocketClient implements AutoCloseable {
    private static final int RESPONSE_TIMEOUT_SECONDS = 30;

    private final String host;
    private final int port;
    private final MessageListener messageListener;
    private final ConcurrentHashMap<String, CompletableFuture<Response>> pendingRequests
            = new ConcurrentHashMap<>();
    private volatile Socket socket;
    private BufferedWriter writer;
    private volatile boolean connected;

    public SocketClient(String host, int port, MessageListener messageListener) {
        this.host = host;
        this.port = port;
        this.messageListener = messageListener;
    }

    public synchronized void connect() throws IOException {
        if (socket != null && !socket.isClosed()) {
            throw new IOException("Client is already connected.");
        }
        Socket newSocket = new Socket();
        socket = newSocket;
        try {
            newSocket.connect(new InetSocketAddress(host, port), 5_000);
            newSocket.setKeepAlive(true);
            writer = new BufferedWriter(new OutputStreamWriter(
                    newSocket.getOutputStream(), StandardCharsets.UTF_8));
            connected = true;

            Thread readerThread = new Thread(() -> readMessages(newSocket), "auction-client-reader");
            readerThread.setDaemon(true);
            readerThread.start();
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
        CompletableFuture<Response> responseFuture = new CompletableFuture<>();
        pendingRequests.put(request.getRequestId(), responseFuture);

        try {
            synchronized (this) {
                if (socket == null || socket.isClosed()) {
                    throw new IOException("Client is not connected.");
                }
                writer.write(JsonCodec.toJson(request));
                writer.newLine();
                writer.flush();
            }
            return responseFuture.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException exception) {
            throw new IOException("Could not receive a response from the server.", exception);
        } finally {
            pendingRequests.remove(request.getRequestId());
        }
    }

    private void readMessages(Socket readerSocket) {
        IOException terminalError = new IOException("Auction server closed the TCP connection.");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                readerSocket.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                try {
                    Response response = JsonCodec.fromJson(line, Response.class);
                    if (response == null) continue;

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
                } catch (JsonParseException | IllegalStateException exception) {
                    System.err.println("Server sent invalid JSON: " + exception.getMessage());
                }
            }
        } catch (IOException exception) {
            terminalError = exception;
        } finally {
            boolean ownsCurrentConnection;
            synchronized (this) {
                ownsCurrentConnection = socket == readerSocket;
                if (ownsCurrentConnection) {
                    connected = false;
                    writer = null;
                    socket = null;
                }
            }
            if (ownsCurrentConnection) {
                for (CompletableFuture<Response> responseFuture : pendingRequests.values()) {
                    responseFuture.completeExceptionally(terminalError);
                }
                pendingRequests.clear();
            }
            try {
                readerSocket.close();
            } catch (IOException ignored) {
                // Socket đã đóng hoặc mất kết nối.
            }
        }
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
        Socket current = socket;
        socket = null;
        writer = null;
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
                // Kết nối đã đóng.
            }
        }
    }
}
