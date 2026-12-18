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
        storage.<HashMap<String, Auction>>load(FILE_NAME).ifPresent(loaded ->
                loaded.forEach((id, auction) -> auctions.put(id, auction.copy())));
    }

    @Override
    public synchronized Auction save(Auction auction) {
        Auction previous = auctions.get(auction.getId());
        Auction defensiveCopy = auction.copy();
        auctions.put(auction.getId(), defensiveCopy);
        try {
            HashMap<String, Auction> snapshot = new HashMap<>(auctions.size());
            auctions.forEach((id, value) -> snapshot.put(id, value.copy()));
            storage.save(FILE_NAME, snapshot);
            return defensiveCopy.copy();
        } catch (RuntimeException failure) {
            if (previous == null) {
                auctions.remove(auction.getId());
            } else {
                auctions.put(auction.getId(), previous);
            }
            throw failure;
        }
    }

    @Override
    public Optional<Auction> findById(String id) {
        Auction found = auctions.get(id);
        return found == null ? Optional.empty() : Optional.of(found.copy());
    }

    @Override
    public List<Auction> findAll() {
        List<Auction> copy = new ArrayList<>(auctions.size());
        for (Auction auction : auctions.values()) {
            copy.add(auction.copy());
        }
        return copy;
    }

    @Override
    public List<Auction> findByStatus(AuctionStatus status) {
        return auctions.values().stream()
                .filter(a -> a.getStatus() == status)
                .map(Auction::copy)
                .collect(Collectors.toList());
    }
}
