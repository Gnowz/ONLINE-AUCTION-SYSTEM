package com.auction.client.config;

import java.util.Locale;

public enum StartupMode {
    SELECT,
    HOST,
    JOIN;

    public static StartupMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return SELECT;
        }
        try {
            return StartupMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return SELECT;
        }
    }
}
