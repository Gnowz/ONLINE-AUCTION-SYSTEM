package com.auction.client.config;

import com.auction.storage.DataDirectoryManager;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Loads and saves {@code auction.properties} and provides LAN / Radmin VPN endpoint validation
 * and TCP reachability checks without hard-coding IP addresses or embedding VPN software.
 */
public final class AppConfigService {
    public static final String FILE_NAME = "auction.properties";
    public static final String PROP_CONFIG_PATH = "auction.config";

    private final Path configPath;

    public AppConfigService() {
        this(resolveDefaultConfigPath());
    }

    public AppConfigService(Path configPath) {
        this.configPath = configPath.toAbsolutePath().normalize();
    }

    public static Path resolveDefaultConfigPath() {
        String explicit = System.getProperty(PROP_CONFIG_PATH);
        if (explicit != null && !explicit.isBlank()) {
            return Path.of(explicit.trim()).toAbsolutePath().normalize();
        }
        Path workingDirFile = Path.of(FILE_NAME).toAbsolutePath().normalize();
        if (Files.isRegularFile(workingDirFile)) {
            return workingDirFile;
        }
        if (!DataDirectoryManager.isProtectedInstallPath(workingDirFile.getParent())) {
            Path appDataDir = DataDirectoryManager.defaultAppDataDirectory();
            Path parent = appDataDir.getParent() != null ? appDataDir.getParent() : appDataDir;
            Path userConfigFile = parent.resolve(FILE_NAME);
            if (Files.isRegularFile(userConfigFile)) {
                return userConfigFile;
            }
            return workingDirFile;
        }
        Path appDataDir = DataDirectoryManager.defaultAppDataDirectory();
        Path parent = appDataDir.getParent() != null ? appDataDir.getParent() : appDataDir;
        return parent.resolve(FILE_NAME);
    }

    public Path getConfigPath() {
        return configPath;
    }

    public AppConfig load() {
        AppConfig defaults = AppConfig.defaults();
        if (!Files.isRegularFile(configPath)) {
            return defaults;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(configPath)) {
            props.load(in);
        } catch (IOException ignored) {
            return defaults;
        }
        StartupMode mode = StartupMode.parse(props.getProperty("startup.mode", defaults.getStartupMode().name()));
        String host = props.getProperty("server.host", defaults.getServerHost()).trim();
        int port = parsePort(props.getProperty("server.port"), defaults.getServerPort());
        String dataDir = props.getProperty("server.data.dir", defaults.getServerDataDir()).trim();
        ZoneId zone = AppConfig.parseZoneOrDefault(props.getProperty("timezone", defaults.getTimezone().getId()));
        return new AppConfig(mode, host, port, dataDir, zone);
    }

    public void save(AppConfig config) throws IOException {
        if (config.getStartupMode() == StartupMode.JOIN) {
            String error = validateJoinHost(config.getServerHost());
            if (error != null) {
                throw new IllegalArgumentException(error);
            }
        }
        Path target = configPath;
        if (DataDirectoryManager.isProtectedInstallPath(target)) {
            Path appDataDir = DataDirectoryManager.defaultAppDataDirectory();
            Path parent = appDataDir.getParent() != null ? appDataDir.getParent() : appDataDir;
            target = parent.resolve(FILE_NAME);
        }
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Properties props = new Properties();
        props.setProperty("startup.mode", config.getStartupMode().name());
        if (!config.getServerHost().isBlank()) {
            props.setProperty("server.host", config.getServerHost());
        }
        props.setProperty("server.port", String.valueOf(config.getServerPort()));
        if (!config.getServerDataDir().isBlank()) {
            props.setProperty("server.data.dir", config.getServerDataDir());
        }
        props.setProperty("timezone", config.getTimezone().getId());
        try (OutputStream out = Files.newOutputStream(target)) {
            props.store(out, "Online Auction System Startup Configuration");
        }
    }

    /**
     * Validates a Join destination address according to Host/Join networking rules.
     * Returns {@code null} when valid, or a user-readable validation message when invalid.
     */
    public static String validateJoinHost(String host) {
        if (host == null || host.isBlank()) {
            return "Enter the Host computer's LAN or Radmin VPN IPv4 address.";
        }
        String trimmed = host.trim();
        if ("0.0.0.0".equals(trimmed) || "::".equals(trimmed) || "0:0:0:0:0:0:0:0".equals(trimmed)) {
            return "0.0.0.0 is a wildcard bind address and cannot be used as a remote Join destination.";
        }
        if (trimmed.contains(" ") || trimmed.contains("://")) {
            return "Enter a plain IPv4 address or hostname without spaces or URL prefixes.";
        }
        return null;
    }

    public static boolean isLoopbackAddress(String host) {
        if (host == null) {
            return false;
        }
        String trimmed = host.trim().toLowerCase(Locale.ROOT);
        return "127.0.0.1".equals(trimmed) || "localhost".equals(trimmed) || "::1".equals(trimmed);
    }

    public static boolean isTcpReachable(String host, int port, int timeoutMillis) {
        if (validateJoinHost(host) != null || port < 1 || port > 65535) {
            return false;
        }
        try (Socket probe = new Socket()) {
            probe.connect(new InetSocketAddress(host.trim(), port), Math.max(250, timeoutMillis));
            return true;
        } catch (IOException unreachable) {
            return false;
        }
    }

    /**
     * Enumerates active non-loopback IPv4 addresses on this computer so a Host user can see
     * candidate LAN / Radmin VPN addresses to share with participants.
     */
    public static List<String> detectLocalShareableIpv4() {
        List<String> addresses = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) {
                return addresses;
            }
            while (interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> inetAddresses = iface.getInetAddresses();
                while (inetAddresses.hasMoreElements()) {
                    InetAddress addr = inetAddresses.nextElement();
                    if (addr instanceof Inet4Address ipv4
                            && !ipv4.isLoopbackAddress()
                            && !ipv4.isLinkLocalAddress()
                            && !ipv4.isAnyLocalAddress()) {
                        String displayName = iface.getDisplayName() == null ? iface.getName() : iface.getDisplayName();
                        addresses.add(ipv4.getHostAddress() + " (" + displayName + ")");
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return addresses;
    }

    private static int parsePort(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return (parsed >= 1 && parsed <= 65535) ? parsed : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
