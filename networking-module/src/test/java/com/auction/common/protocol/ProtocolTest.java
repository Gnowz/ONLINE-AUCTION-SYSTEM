package com.auction.common.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class ProtocolTest {
    @Test
    void requestCanBeConvertedToJsonAndBack() {
        JsonObject data = new JsonObject();
        data.addProperty("amount", 250000);

        Request original = Request.create(CommandType.PLACE_BID, data);
        Request copy = JsonCodec.fromJson(JsonCodec.toJson(original), Request.class);

        assertNotNull(original.getRequestId());
        assertEquals(original.getRequestId(), copy.getRequestId());
        assertEquals("PLACE_BID", copy.getCommand());
        assertEquals(250000, copy.getData().get("amount").getAsInt());
    }

    @Test
    void responseCanBeConvertedToJsonAndBack() {
        Response original = Response.success("request-1", "Done", new JsonObject());
        Response copy = JsonCodec.fromJson(JsonCodec.toJson(original), Response.class);

        assertEquals("request-1", copy.getResponseTo());
        assertTrue(copy.isSuccess());
        assertEquals("Done", copy.getMessage());
        assertNull(copy.getEventType());
    }

    @Test
    void eventDoesNotBelongToOneRequest() {
        Response event = Response.event("BID_UPDATED", "New bid", new JsonObject());

        assertNull(event.getResponseTo());
        assertEquals("BID_UPDATED", event.getEventType());
    }
}
