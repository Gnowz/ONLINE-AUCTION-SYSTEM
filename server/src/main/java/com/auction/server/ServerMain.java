package com.auction.server;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.service.BidService;
import com.auction.product.service.ProductService;
import com.auction.server.network.SocketServer;
import com.auction.storage.StorageContext;
import com.auction.user.service.PasswordHasher;
import com.auction.user.service.UserManager;

import java.nio.file.Path;

public final class ServerMain {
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
        AuctionRequestHandler requestHandler = new AuctionRequestHandler(productService,
                new UserManager(), storage.users(), new PasswordHasher(),
                storage.auctions(), bidService);

        try (SocketServer server = new SocketServer(port, requestHandler)) {
            server.start();
        }
    }
}
