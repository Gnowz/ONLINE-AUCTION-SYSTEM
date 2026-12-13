package com.auction.server.network;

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

/** Đọc yêu cầu và gửi phản hồi cho một Client. */
public class ClientHandler implements Runnable {
    private final Socket socket;
    private final ClientManager clientManager;
    private final RequestHandler requestHandler;
    private BufferedWriter writer;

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
                handleLine(line);
            }
        } catch (IOException exception) {
            // Client đóng kết nối hoặc mạng bị ngắt.
            System.out.println("Client disconnected: " + socket.getRemoteSocketAddress());
        } finally {
            clientManager.removeClient(this);
            try {
                socket.close();
            } catch (IOException ignored) {
                // Kết nối đã đóng, không cần xử lý thêm.
            }
        }
    }

    private void handleLine(String line) {
        Request request;
        try {
            request = JsonCodec.fromJson(line, Request.class);
            if (request == null || request.getCommand() == null) {
                sendResponse(Response.failure(null, "Request is missing a command."));
                return;
            }
        } catch (JsonParseException exception) {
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

    public synchronized void sendResponse(Response response) {
        if (writer == null) {
            return;
        }

        try {
            writer.write(JsonCodec.toJson(response));
            writer.newLine();
            writer.flush();
        } catch (IOException exception) {
            // Lần đọc tiếp theo sẽ dọn kết nối khỏi ClientManager.
            try {
                socket.close();
            } catch (IOException ignored) {
                // Kết nối đã đóng.
            }
        }
    }

    public void broadcast(Response response) {
        clientManager.broadcast(response);
    }
}
