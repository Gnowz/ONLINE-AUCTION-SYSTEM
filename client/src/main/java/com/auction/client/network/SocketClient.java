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
    private Socket socket;
    private BufferedWriter writer;

    public SocketClient(String host, int port, MessageListener messageListener) {
        this.host = host;
        this.port = port;
        this.messageListener = messageListener;
    }

    public synchronized void connect() throws IOException {
        if (socket != null && !socket.isClosed()) {
            throw new IOException("Client is already connected.");
        }
        socket = new Socket(host, port);
        writer = new BufferedWriter(new OutputStreamWriter(
                socket.getOutputStream(), StandardCharsets.UTF_8));

        Thread readerThread = new Thread(this::readMessages, "auction-client-reader");
        readerThread.setDaemon(true);
        readerThread.start();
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

    private void readMessages() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                socket.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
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
                        messageListener.onMessage(response);
                    }
                } catch (JsonParseException exception) {
                    System.out.println("Server sent invalid JSON.");
                }
            }
        } catch (IOException exception) {
            // Báo cho các yêu cầu đang chờ rằng kết nối đã bị ngắt.
            for (CompletableFuture<Response> responseFuture : pendingRequests.values()) {
                responseFuture.completeExceptionally(exception);
            }
        }
    }

    @Override
    public synchronized void close() {
        IOException closed = new IOException("Client connection was closed.");
        for (CompletableFuture<Response> future : pendingRequests.values()) {
            future.completeExceptionally(closed);
        }
        pendingRequests.clear();
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Kết nối đã đóng.
            }
        }
    }
}
