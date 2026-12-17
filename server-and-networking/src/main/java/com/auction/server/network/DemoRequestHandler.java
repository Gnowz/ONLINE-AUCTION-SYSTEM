package com.auction.server.network;

import com.auction.common.protocol.CommandType;
import com.auction.common.protocol.Request;
import com.auction.common.protocol.Response;
import com.google.gson.JsonObject;

/** Bộ xử lý minh họa để chạy thử module độc lập. */
public class DemoRequestHandler implements RequestHandler {
    @Override
    public Response handleRequest(Request request, ClientHandler clientHandler) {
        CommandType command;
        try {
            command = CommandType.valueOf(request.getCommand());
        } catch (IllegalArgumentException exception) {
            return Response.failure(request.getRequestId(), "Unknown command.");
        }

        if (command == CommandType.PLACE_BID) {
            return handlePlaceBid(request, clientHandler);
        }

        // Nhóm có thể thay các phản hồi minh họa này bằng lời gọi Service thật.
        return Response.success(request.getRequestId(),
                "Received command: " + command.name(), new JsonObject());
    }

    private Response handlePlaceBid(Request request, ClientHandler clientHandler) {
        try {
            double amount = request.getData().get("amount").getAsDouble();
            if (amount <= 0) {
                return Response.failure(request.getRequestId(), "Bid amount must be positive.");
            }

            JsonObject bidData = new JsonObject();
            bidData.addProperty("amount", amount);

            // Gửi kết quả cho người đặt giá và thông báo cho mọi Client đang kết nối.
            clientHandler.broadcast(Response.event(
                    "BID_UPDATED", "A new bid has been placed.", bidData));
            return Response.success(request.getRequestId(), "Bid received.", bidData);
        } catch (RuntimeException exception) {
            return Response.failure(request.getRequestId(), "Bid amount is missing or invalid.");
        }
    }
}
