package com.auction.storage.repository;

import com.auction.auction.repository.AuctionRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.model.Auction;
import com.auction.storage.file.FileStorageService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class FileAuctionRepository implements AuctionRepository {
    private static final String FILE_NAME = "auctions.dat";

    private final FileStorageService storage;
    private final Map<String, Auction> auctions = new ConcurrentHashMap<>();

    public FileAuctionRepository(FileStorageService storage) {
        this.storage = Objects.requireNonNull(storage);
        storage.<HashMap<String, Auction>>load(FILE_NAME).ifPresent(auctions::putAll);
    }

    @Override
    public synchronized Auction save(Auction auction) {
        auctions.put(auction.getId(), auction);
        storage.save(FILE_NAME, new HashMap<>(auctions));
        return auction;
    }

    @Override
    public Optional<Auction> findById(String id) {
        return Optional.ofNullable(auctions.get(id));
    }

    @Override
    public List<Auction> findAll() {
        return new ArrayList<>(auctions.values());
    }

    @Override
    public List<Auction> findByStatus(AuctionStatus status) {
        return auctions.values().stream()
                .filter(auction -> auction.getStatus() == status)
                .collect(Collectors.toList());
    }
}