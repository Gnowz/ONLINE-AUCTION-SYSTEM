package com.auction.server;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.config.AntiSnipingPolicy;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.service.BidService;
import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.User;
import com.auction.product.service.ProductService;
import com.auction.server.network.SocketServer;
import com.auction.storage.DataDirectoryManager;
import com.auction.storage.StorageContext;
import com.auction.storage.integrity.DataIntegrityChecker;
import com.auction.user.service.PasswordHasher;
import com.auction.user.service.UserManager;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

public final class ServerMain {
    private static final int DEFAULT_PORT = 5000;

    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535.");
        }
        Path dataDirectory;
        if (args.length > 1) {
            dataDirectory = Path.of(args[1]);
        } else {
            dataDirectory = resolveDefaultHostDataDir();
        }

        try (SocketServer server = createSocketServer(port, dataDirectory)) {
            server.start();
        }
    }

    public static Path resolveDefaultHostDataDir() throws IOException {
        Path legacyRelative = Path.of("data");
        if (!DataDirectoryManager.isProtectedInstallPath(legacyRelative)
                && java.nio.file.Files.isDirectory(legacyRelative)) {
            // Preserve existing ./data when launched from the repository root, while also
            // keeping %LOCALAPPDATA%\OnlineAuctionSystem\data automatic for packaged installs.
            return legacyRelative.toAbsolutePath().normalize();
        }
        return DataDirectoryManager.resolveAndMigrate(null, legacyRelative).resolvedDataDir();
    }

    /** Creates the same authoritative server stack used by standalone and embedded Host mode. */
    public static SocketServer createSocketServer(int port, Path dataDirectory) {
        return createSocketServer(port, dataDirectory, resolveAntiSnipingPolicy(), Clock.systemUTC());
    }

    public static SocketServer createSocketServer(int port, Path dataDirectory,
                                                  AntiSnipingPolicy antiSnipingPolicy,
                                                  Clock clock) {
        StorageContext storage = new StorageContext(dataDirectory);
        DataIntegrityChecker integrityChecker = new DataIntegrityChecker(
                storage.auctions(), storage.bids(), storage.autoBids());
        List<String> problems = integrityChecker.check();
        if (!problems.isEmpty()) {
            System.err.println("Storage integrity warnings on startup: " + problems);
        }

        ProductService productService = new ProductService(
                storage.items(), storage.users(), storage.auctions());
        AuctionLockManager lockManager = new AuctionLockManager();
        BidService bidService = new BidService(
                storage.auctions(), storage.bids(), storage.autoBids(),
                lockManager, new AuctionEventPublisher(), clock, antiSnipingPolicy);
        PasswordHasher passwordHasher = new PasswordHasher();
        UserManager userManager = createUserManager(storage, passwordHasher);
        AuctionRequestHandler requestHandler = new AuctionRequestHandler(
                productService, userManager, storage.users(), passwordHasher,
                storage.auctions(), storage.bids(), bidService, integrityChecker,
                clock, 500L);
        return new SocketServer(port, requestHandler);
    }

    private static AntiSnipingPolicy resolveAntiSnipingPolicy() {
        long windowSec = Long.getLong("auction.antisniping.window.seconds", 30L);
        long extensionSec = Long.getLong("auction.antisniping.extension.seconds", 120L);
        return AntiSnipingPolicy.ofSeconds(Math.max(0L, windowSec), Math.max(0L, extensionSec));
    }

    /**
     * Loads all persisted users into UserManager and provisions an initial administrator from
     * environment variables if none exists yet. No default password is embedded in source code.
     */
    private static UserManager createUserManager(StorageContext storage, PasswordHasher passwordHasher) {
        List<User> persistedUsers = storage.users().findAll();
        Admin existingAdmin = persistedUsers.stream()
                .filter(user -> user.getRole() == UserRole.ADMIN)
                .filter(Admin.class::isInstance)
                .map(Admin.class::cast)
                .findFirst()
                .orElse(null);

        if (existingAdmin == null) {
            String username = System.getenv("AUCTION_ADMIN_USERNAME");
            String password = System.getenv("AUCTION_ADMIN_PASSWORD");
            String email = System.getenv("AUCTION_ADMIN_EMAIL");
            if (isValidAdminConfiguration(username, password, email)) {
                existingAdmin = new Admin(username.trim(), passwordHasher.hashPassword(password), email.trim());
                storage.users().save(existingAdmin);
                System.out.println("Initial administrator account created from environment configuration.");
            } else {
                System.out.println("No valid administrator account configured. Set AUCTION_ADMIN_USERNAME, "
                        + "AUCTION_ADMIN_PASSWORD (8-1024 characters) and AUCTION_ADMIN_EMAIL to provision one.");
            }
        }

        UserManager manager = existingAdmin == null ? new UserManager() : new UserManager(existingAdmin);
        for (User persisted : storage.users().findAll()) {
            manager.synchronizeUser(persisted);
        }
        return manager;
    }

    private static boolean isValidAdminConfiguration(String username, String password, String email) {
        return isNotBlank(username) && username.trim().matches("[A-Za-z0-9._-]{3,50}")
                && password != null && password.length() >= 8 && password.length() <= 1024
                && email != null && email.length() <= 254
                && email.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
