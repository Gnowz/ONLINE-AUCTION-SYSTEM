package com.auction.common.protocol;

import com.google.gson.JsonObject;

/** Phản hồi thông thường hoặc thông báo được Server gửi đến Client. */
public class Response {
    private String responseTo;
    private boolean success;
    private String message;
    private JsonObject data;
    private String eventType;

    // Gson cần constructor rỗng để đọc JSON.
    public Response() {
    }

    private Response(String responseTo, boolean success, String message,
                     JsonObject data, String eventType) {
        this.responseTo = responseTo;
        this.success = success;
        this.message = message;
        this.data = data == null ? new JsonObject() : data;
        this.eventType = eventType;
    }

    public static Response success(String requestId, String message, JsonObject data) {
        return new Response(requestId, true, message, data, null);
    }

    public static Response failure(String requestId, String message) {
        return new Response(requestId, false, message, new JsonObject(), null);
    }

    public static Response event(String eventType, String message, JsonObject data) {
        return new Response(null, true, message, data, eventType);
    }

    public String getResponseTo() {
        return responseTo;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }

    public JsonObject getData() {
        return data == null ? new JsonObject() : data;
    }

    public String getEventType() {
        return eventType;
    }
}
