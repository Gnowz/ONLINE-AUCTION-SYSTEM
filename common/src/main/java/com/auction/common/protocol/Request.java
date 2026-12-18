package com.auction.common.protocol;

import com.google.gson.JsonObject;
import java.util.UUID;

/** Một yêu cầu được gửi từ Client đến Server. */
public class Request {
    private String requestId;
    private String command;
    private JsonObject data;

    // Gson cần constructor rỗng để đọc JSON.
    public Request() {
    }

    public Request(String requestId, String command, JsonObject data) {
        this.requestId = requestId;
        this.command = command;
        this.data = data == null ? new JsonObject() : data;
    }

    public static Request create(CommandType command, JsonObject data) {
        return new Request(UUID.randomUUID().toString(), command.name(), data);
    }

    public String getRequestId() {
        return requestId;
    }

    public String getCommand() {
        return command;
    }

    public JsonObject getData() {
        return data == null ? new JsonObject() : data;
    }
}
