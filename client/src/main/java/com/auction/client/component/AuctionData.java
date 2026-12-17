package com.auction.client.component;

import com.auction.common.protocol.Response;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class AuctionData {
    private AuctionData() { }

    public static CompletableFuture<List<Entry>> load(CompletableFuture<Response> auctionsFuture,
                                                       CompletableFuture<Response> productsFuture) {
        return auctionsFuture.thenCombine(productsFuture, AuctionData::merge);
    }

    public static List<Entry> merge(Response auctionsResponse, Response productsResponse) {
        if (auctionsResponse == null || !auctionsResponse.isSuccess()) {
            throw new IllegalStateException(auctionsResponse == null ? "Auction response is empty." : auctionsResponse.getMessage());
        }
        if (productsResponse == null || !productsResponse.isSuccess()) {
            throw new IllegalStateException(productsResponse == null ? "Product response is empty." : productsResponse.getMessage());
        }
        JsonArray auctions = array(auctionsResponse.getData(), "auctions");
        JsonArray products = array(productsResponse.getData(), "products");
        Map<String, JsonObject> productById = new HashMap<>();
        for (int i = 0; i < products.size(); i++) {
            JsonObject product = products.get(i).getAsJsonObject();
            productById.put(value(product, "itemId"), product);
        }
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < auctions.size(); i++) {
            JsonObject auction = auctions.get(i).getAsJsonObject();
            JsonObject product = productById.get(value(auction, "itemId"));
            if (product != null) entries.add(new Entry(auction, product));
        }
        return entries;
    }

    public static JsonArray array(JsonObject object, String field) {
        return object != null && object.has(field) && object.get(field).isJsonArray()
                ? object.getAsJsonArray(field) : new JsonArray();
    }

    public static String value(JsonObject object, String field) {
        return object != null && object.has(field) && !object.get(field).isJsonNull()
                ? object.get(field).getAsString() : "";
    }

    public record Entry(JsonObject auction, JsonObject product) { }
}
