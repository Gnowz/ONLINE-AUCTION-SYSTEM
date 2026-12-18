package com.auction.client.util;

import javafx.scene.image.Image;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded LRU cache for decoded Base64 product images so Marketplace filtering and updates
 * reuse decoded {@link Image} textures without repeated Base64/PNG decoding on the UI thread.
 */
public final class ImageCache {
    private static final int MAX_ENTRIES = 128;
    private static final Map<String, Image> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Image> eldest) {
                    return size() > MAX_ENTRIES;
                }
            });

    private ImageCache() {
    }

    public static Image decode(String base64, double width, double height, boolean preserveRatio) {
        if (base64 == null || base64.isBlank()) {
            return null;
        }
        String key = base64.hashCode() + ":" + base64.length() + ":" + (int) width + "x" + (int) height + ":" + preserveRatio;
        Image cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            Image image = new Image(new ByteArrayInputStream(bytes), width, height, preserveRatio, true);
            if (!image.isError()) {
                CACHE.put(key, image);
                return image;
            }
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }
}
