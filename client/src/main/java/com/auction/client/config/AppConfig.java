package com.auction.client.config;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Immutable per-machine client/host startup configuration backed by {@code auction.properties}.
 */
public final class AppConfig {
    public static final int DEFAULT_PORT = 5000;
    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final StartupMode startupMode;
    private final String serverHost;
    private final int serverPort;
    private final String serverDataDir;
    private final ZoneId timezone;

    public AppConfig(StartupMode startupMode, String serverHost, int serverPort,
                     String serverDataDir, ZoneId timezone) {
        this.startupMode = startupMode == null ? StartupMode.SELECT : startupMode;
        this.serverHost = serverHost == null ? "" : serverHost.trim();
        this.serverPort = (serverPort >= 1 && serverPort <= 65535) ? serverPort : DEFAULT_PORT;
        this.serverDataDir = serverDataDir == null ? "" : serverDataDir.trim();
        this.timezone = timezone == null ? DEFAULT_ZONE : timezone;
    }

    public static AppConfig defaults() {
        String propHost = System.getProperty("auction.host", "").trim();
        int propPort = Integer.getInteger("auction.port", DEFAULT_PORT);
        return new AppConfig(StartupMode.SELECT, propHost, propPort, "", DEFAULT_ZONE);
    }

    public static ZoneId parseZoneOrDefault(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_ZONE;
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (DateTimeException ignored) {
            return DEFAULT_ZONE;
        }
    }

    public StartupMode getStartupMode() {
        return startupMode;
    }

    public String getServerHost() {
        return serverHost;
    }

    public int getServerPort() {
        return serverPort;
    }

    public String getServerDataDir() {
        return serverDataDir;
    }

    public ZoneId getTimezone() {
        return timezone;
    }

    public AppConfig withMode(StartupMode newMode) {
        return new AppConfig(newMode, serverHost, serverPort, serverDataDir, timezone);
    }

    public AppConfig withEndpoint(StartupMode newMode, String host, int port) {
        return new AppConfig(newMode, host, port, serverDataDir, timezone);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AppConfig that)) return false;
        return serverPort == that.serverPort
                && startupMode == that.startupMode
                && Objects.equals(serverHost, that.serverHost)
                && Objects.equals(serverDataDir, that.serverDataDir)
                && Objects.equals(timezone, that.timezone);
    }

    @Override
    public int hashCode() {
        return Objects.hash(startupMode, serverHost, serverPort, serverDataDir, timezone);
    }
}
