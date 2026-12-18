package com.auction.storage;

import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.AutoBidRepository;
import com.auction.auction.repository.BidRepository;
import com.auction.product.repository.ItemRepository;
import com.auction.storage.file.FileStorageService;
import com.auction.storage.repository.FileAuctionRepository;
import com.auction.storage.repository.FileAutoBidRepository;
import com.auction.storage.repository.FileBidRepository;
import com.auction.storage.repository.FileItemRepository;
import com.auction.storage.repository.FileUserRepository;
import com.auction.user.repository.UserRepository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

public class StorageContext {
    private final Path dataDir;
    private final UserRepository userRepository;
    private final ItemRepository itemRepository;
    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final AutoBidRepository autoBidRepository;

    public StorageContext(Path dataDir) {
        this.dataDir = dataDir.toAbsolutePath().normalize();
        FileStorageService storage = new FileStorageService(this.dataDir);
        this.userRepository = new FileUserRepository(storage);
        this.itemRepository = new FileItemRepository(storage);
        this.auctionRepository = new FileAuctionRepository(storage);
        this.bidRepository = new FileBidRepository(storage);
        this.autoBidRepository = new FileAutoBidRepository(storage);
    }

    public static StorageContext withDefaultDirectory() {
        try {
            DataDirectoryManager.MigrationReport report =
                    DataDirectoryManager.resolveAndMigrate(null, Path.of("data"));
            return new StorageContext(report.resolvedDataDir());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to initialize default storage directory.", e);
        }
    }

    public Path dataDirectory() {
        return dataDir;
    }

    public UserRepository users() {
        return userRepository;
    }

    public ItemRepository items() {
        return itemRepository;
    }

    public AuctionRepository auctions() {
        return auctionRepository;
    }

    public BidRepository bids() {
        return bidRepository;
    }

    public AutoBidRepository autoBids() {
        return autoBidRepository;
    }
}
