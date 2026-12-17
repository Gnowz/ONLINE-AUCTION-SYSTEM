package com.auction.server;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.service.BidService;
import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.product.service.ProductService;
import com.auction.server.network.SocketServer;
import com.auction.storage.StorageContext;
import com.auction.user.service.PasswordHasher;
import com.auction.user.service.UserManager;

import java.nio.file.Path;

public final class
ServerMain {
    private static final int DEFAULT_PORT = 5000;

    private ServerMain() {
    }

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535.");
        }
        Path dataDirectory = args.length > 1 ? Path.of(args[1]) : Path.of("data");

        StorageContext storage = new StorageContext(dataDirectory);
        ProductService productService = new ProductService(
                storage.items(), storage.users(), storage.auctions());
        BidService bidService = new BidService(storage.auctions(), storage.bids(),
                new AuctionLockManager(), new AuctionEventPublisher());
        PasswordHasher passwordHasher = new PasswordHasher();
        UserManager userManager = createUserManager(storage, passwordHasher);
        AuctionRequestHandler requestHandler = new AuctionRequestHandler(productService,
                userManager, storage.users(), passwordHasher, storage.auctions(), bidService);

        try (SocketServer server = new SocketServer(port, requestHandler)) {
            server.start();
        }
    }

    /**
     * Uses an existing persisted administrator or creates one from environment variables.
     * No default password is embedded in source code.
     */
    private static UserManager createUserManager(StorageContext storage, PasswordHasher passwordHasher) {
        Admin existingAdmin = storage.users().findAll().stream()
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
        return existingAdmin == null ? new UserManager() : new UserManager(existingAdmin);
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
