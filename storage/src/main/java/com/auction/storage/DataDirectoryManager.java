package com.auction.storage;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Resolves the authoritative data directory for Windows/desktop deployments and safely
 * migrates legacy {@code ./data} files into {@code %LOCALAPPDATA%\OnlineAuctionSystem\data}
 * without storing mutable records inside protected installation folders (e.g. Program Files).
 */
public final class DataDirectoryManager {
    public static final String APP_DIR_NAME = "OnlineAuctionSystem";
    private static final DateTimeFormatter BACKUP_TS =
            DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").withZone(ZoneOffset.UTC);

    public record MigrationReport(
            Path resolvedDataDir,
            Path backupDir,
            List<String> migratedFiles,
            List<String> skippedNewerTargetFiles
    ) {
    }

    private DataDirectoryManager() {
    }

    public static Path defaultAppDataDirectory() {
        return defaultAppDataDirectory(System.getenv(), System.getProperty("os.name", ""),
                System.getProperty("user.home", "."));
    }

    public static Path defaultAppDataDirectory(Map<String, String> env, String osName, String userHome) {
        String localAppData = env.get("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            return Path.of(localAppData.trim(), APP_DIR_NAME, "data");
        }
        String lowerOs = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (lowerOs.contains("win")) {
            return Path.of(userHome, "AppData", "Local", APP_DIR_NAME, "data");
        }
        String xdgData = env.get("XDG_DATA_HOME");
        if (xdgData != null && !xdgData.isBlank()) {
            return Path.of(xdgData.trim(), APP_DIR_NAME, "data");
        }
        return Path.of(userHome, ".local", "share", APP_DIR_NAME, "data");
    }

    public static boolean isProtectedInstallPath(Path path) {
        if (path == null) {
            return false;
        }
        String normalized = path.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
        if (normalized.contains("\\program files\\")
                || normalized.contains("\\program files (x86)\\")
                || normalized.startsWith("/usr/")
                || normalized.startsWith("/opt/")) {
            return true;
        }
        Path check = path.toAbsolutePath().normalize();
        while (check != null && !Files.exists(check)) {
            check = check.getParent();
        }
        return check != null && !Files.isWritable(check);
    }

    /**
     * Resolves the active Host data directory:
     * <ul>
     *   <li>If {@code configuredPath} is specified and not inside a protected installation folder, uses it.</li>
     *   <li>Otherwise resolves the OS application-data directory (e.g. {@code %LOCALAPPDATA%\OnlineAuctionSystem\data})
     *       and safely migrates any existing records from {@code legacyDir} (such as {@code ./data}) with backups.</li>
     * </ul>
     */
    public static MigrationReport resolveAndMigrate(Path configuredPath, Path legacyDir) throws IOException {
        Path appDataTarget = defaultAppDataDirectory();
        Path target;
        if (configuredPath != null && !isProtectedInstallPath(configuredPath)) {
            target = configuredPath.toAbsolutePath().normalize();
        } else {
            target = appDataTarget.toAbsolutePath().normalize();
        }
        Files.createDirectories(target);

        if (legacyDir != null) {
            Path normalizedLegacy = legacyDir.toAbsolutePath().normalize();
            if (!normalizedLegacy.equals(target) && hasDataFiles(normalizedLegacy)) {
                return migrateLegacyDirectory(normalizedLegacy, target);
            }
        }
        return new MigrationReport(target, null, List.of(), List.of());
    }

    public static MigrationReport migrateLegacyDirectory(Path legacyDir, Path targetDir) throws IOException {
        Files.createDirectories(targetDir);
        if (!hasDataFiles(legacyDir)) {
            return new MigrationReport(targetDir, null, List.of(), List.of());
        }

        List<Path> legacyFiles = listDataFiles(legacyDir);
        String stamp = BACKUP_TS.format(Instant.now());
        Path parentRoot = targetDir.getParent() != null ? targetDir.getParent() : targetDir;
        Path backupDir = parentRoot.resolve("backups").resolve("migration-" + stamp);
        Files.createDirectories(backupDir.resolve("legacy-source"));

        // 1. Always back up all legacy source files before touching targetDir.
        for (Path sourceFile : legacyFiles) {
            Files.copy(sourceFile, backupDir.resolve("legacy-source").resolve(sourceFile.getFileName()),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        }

        List<String> migrated = new ArrayList<>();
        List<String> skippedNewer = new ArrayList<>();

        // 2. Copy records into targetDir while never overwriting newer target data.
        for (Path sourceFile : legacyFiles) {
            String fileName = sourceFile.getFileName().toString();
            Path destFile = targetDir.resolve(fileName);
            if (Files.exists(destFile)) {
                FileTime sourceTime = Files.getLastModifiedTime(sourceFile);
                FileTime destTime = Files.getLastModifiedTime(destFile);
                if (destTime.compareTo(sourceTime) >= 0) {
                    skippedNewer.add(fileName);
                    continue;
                }
                Files.createDirectories(backupDir.resolve("replaced-target"));
                Files.copy(destFile, backupDir.resolve("replaced-target").resolve(fileName),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            }
            Files.copy(sourceFile, destFile,
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            migrated.add(fileName);
        }

        Properties manifest = new Properties();
        manifest.setProperty("migratedAtUtc", Instant.now().toString());
        manifest.setProperty("legacySource", legacyDir.toAbsolutePath().toString());
        manifest.setProperty("targetDirectory", targetDir.toAbsolutePath().toString());
        manifest.setProperty("migratedFiles", String.join(",", migrated));
        manifest.setProperty("skippedNewerTargetFiles", String.join(",", skippedNewer));
        try (OutputStream out = Files.newOutputStream(backupDir.resolve("migration-manifest.properties"))) {
            manifest.store(out, "Online Auction System Data Migration Manifest");
        }

        return new MigrationReport(targetDir, backupDir, List.copyOf(migrated), List.copyOf(skippedNewer));
    }

    private static boolean hasDataFiles(Path dir) throws IOException {
        return Files.isDirectory(dir) && !listDataFiles(dir).isEmpty();
    }

    private static List<Path> listDataFiles(Path dir) throws IOException {
        List<Path> files = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return files;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.dat")) {
            for (Path entry : stream) {
                if (Files.isRegularFile(entry)) {
                    files.add(entry);
                }
            }
        }
        return files;
    }
}
