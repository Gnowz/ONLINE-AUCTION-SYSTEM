package com.auction.server.network;

import com.auction.common.protocol.JsonCodec;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Đọc yêu cầu và gửi phản hồi cho một Client trên một kết nối TCP riêng biệt. */
public class ClientHandler implements Runnable {
    private final Socket socket;
    private final ClientManager clientManager;
    private final RequestHandler requestHandler;
    private final Object writeLock = new Object();
    private volatile BufferedWriter writer;

    public ClientHandler(Socket socket, ClientManager clientManager,
                         RequestHandler requestHandler) {
        this.socket = socket;
        this.clientManager = clientManager;
        this.requestHandler = requestHandler;
    }

    @Override
    public void run() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                     socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter socketWriter = new BufferedWriter(new OutputStreamWriter(
                     socket.getOutputStream(), StandardCharsets.UTF_8))) {
            writer = socketWriter;
            clientManager.addClient(this);

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                handleLine(line);
            }
        } catch (IOException exception) {
            // Client closed connection or network dropped.
        } finally {
            writer = null;
            if (clientManager != null) {
                clientManager.removeClient(this);
            }
            if (requestHandler != null) {
                try {
                    requestHandler.onClientDisconnected(this);
                } catch (RuntimeException ignored) {
                }
            }
            close();
        }
    }

    private void handleLine(String line) {
        Request request;
        try {
            request = JsonCodec.fromJson(line, Request.class);
            if (request == null || request.getCommand() == null || request.getCommand().isBlank()) {
                sendResponse(Response.failure(request == null ? null : request.getRequestId(),
                        "Request is missing a command."));
                return;
            }
        } catch (RuntimeException exception) {
            sendResponse(Response.failure(null, "Request is not valid JSON."));
            return;
        }

        try {
            Response response = requestHandler.handleRequest(request, this);
            if (response == null) {
                response = Response.failure(request.getRequestId(), "Request was not handled.");
            }
            sendResponse(response);
        } catch (RuntimeException exception) {
            sendResponse(Response.failure(request.getRequestId(), "Server could not handle request."));
        }
    }

    public void sendResponse(Response response) {
        BufferedWriter activeWriter = writer;
        if (activeWriter == null || response == null) {
            return;
        }
        String payload = JsonCodec.toJson(response);
        synchronized (writeLock) {
            activeWriter = writer;
            if (activeWriter == null) {
                return;
            }
            try {
                activeWriter.write(payload);
                activeWriter.newLine();
                activeWriter.flush();
            } catch (IOException exception) {
                writer = null;
                close();
            }
        }
    }

    public void broadcast(Response response) {
        if (clientManager != null) {
            clientManager.broadcast(response);
        }
    }

    public ClientManager getClientManager() {
        return clientManager;
    }

    public boolean isOpen() {
        return socket != null && !socket.isClosed() && writer != null;
    }

    public void close() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }
}
