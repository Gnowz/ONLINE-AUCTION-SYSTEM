package com.auction.storage;

import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.BidRepository;
import com.auction.product.repository.ItemRepository;
import com.auction.storage.file.FileStorageService;
import com.auction.storage.repository.FileAuctionRepository;
import com.auction.storage.repository.FileBidRepository;
import com.auction.storage.repository.FileItemRepository;
import com.auction.storage.repository.FileUserRepository;
import com.auction.user.repository.UserRepository;

import java.nio.file.Path;

public class StorageContext {
    private final UserRepository userRepository;
    private final ItemRepository itemRepository;
    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;

    public StorageContext(Path dataDir) {
        FileStorageService storage = new FileStorageService(dataDir);
        this.userRepository = new FileUserRepository(storage);
        this.itemRepository = new FileItemRepository(storage);
        this.auctionRepository = new FileAuctionRepository(storage);
        this.bidRepository = new FileBidRepository(storage);
    }

    public static StorageContext withDefaultDirectory() {
        return new StorageContext(Path.of("data"));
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
}