package com.auction.common.protocol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** Chuyển đổi Request/Response thành JSON và ngược lại. */
public final class JsonCodec {
    private static final Gson GSON = new GsonBuilder().create();

    private JsonCodec() {
    }

    public static String toJson(Object object) {
        return GSON.toJson(object);
    }

    public static <T> T fromJson(String json, Class<T> classType) {
        return GSON.fromJson(json, classType);
    }
}
