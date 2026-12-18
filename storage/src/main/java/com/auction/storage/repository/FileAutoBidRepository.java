package com.auction.storage.repository;

import com.auction.auction.repository.AutoBidRepository;
import com.auction.common.model.AutoBidConfig;
import com.auction.storage.file.FileStorageService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Dedicated file-backed repository for private automatic bidding configurations.
 * Stored in {@code autobids.dat} separately from public {@code auctions.dat} and {@code bids.dat}.
 */
public class FileAutoBidRepository implements AutoBidRepository {
    private static final String FILE_NAME = "autobids.dat";
    private final FileStorageService storage;
    private final Map<String, Map<String, AutoBidConfig>> byAuction = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong(0L);

    public FileAutoBidRepository(FileStorageService storage) {
        this.storage = Objects.requireNonNull(storage);
        storage.<HashMap<String, HashMap<String, AutoBidConfig>>>load(FILE_NAME).ifPresent(loaded -> {
            long maxOrder = 0L;
            for (Map.Entry<String, HashMap<String, AutoBidConfig>> entry : loaded.entrySet()) {
                Map<String, AutoBidConfig> map = new ConcurrentHashMap<>();
                for (Map.Entry<String, AutoBidConfig> inner : entry.getValue().entrySet()) {
                    AutoBidConfig copy = inner.getValue().copy();
                    map.put(inner.getKey(), copy);
                    if (copy.getRegistrationOrder() > maxOrder) {
                        maxOrder = copy.getRegistrationOrder();
                    }
                }
                byAuction.put(entry.getKey(), map);
            }
            sequence.set(maxOrder);
        });
    }

    @Override
    public synchronized AutoBidConfig save(AutoBidConfig config) {
        Map<String, AutoBidConfig> map = byAuction.computeIfAbsent(
                config.getAuctionId(), id -> new ConcurrentHashMap<>());
        AutoBidConfig previous = map.get(config.getBidderId());
        AutoBidConfig copy = config.copy();
        map.put(config.getBidderId(), copy);
        if (copy.getRegistrationOrder() > sequence.get()) {
            sequence.set(copy.getRegistrationOrder());
        }
        try {
            persist();
            return copy.copy();
        } catch (RuntimeException failure) {
            if (previous == null) {
                map.remove(config.getBidderId());
            } else {
                map.put(config.getBidderId(), previous);
            }
            throw failure;
        }
    }

    @Override
    public Optional<AutoBidConfig> findByAuctionAndBidder(String auctionId, String bidderId) {
        Map<String, AutoBidConfig> map = byAuction.get(auctionId);
        if (map == null) {
            return Optional.empty();
        }
        AutoBidConfig found = map.get(bidderId);
        return found == null ? Optional.empty() : Optional.of(found.copy());
    }

    @Override
    public List<AutoBidConfig> findActiveByAuctionId(String auctionId) {
        Map<String, AutoBidConfig> map = byAuction.get(auctionId);
        if (map == null) {
            return List.of();
        }
        List<AutoBidConfig> active = new ArrayList<>();
        for (AutoBidConfig config : map.values()) {
            if (config.isActive()) {
                active.add(config.copy());
            }
        }
        return active;
    }

    @Override
    public List<AutoBidConfig> findByBidderId(String bidderId) {
        List<AutoBidConfig> result = new ArrayList<>();
        for (Map<String, AutoBidConfig> map : byAuction.values()) {
            AutoBidConfig config = map.get(bidderId);
            if (config != null && config.isActive()) {
                result.add(config.copy());
            }
        }
        return result;
    }

    @Override
    public synchronized void delete(String auctionId, String bidderId) {
        Map<String, AutoBidConfig> map = byAuction.get(auctionId);
        if (map == null) {
            return;
        }
        AutoBidConfig removed = map.remove(bidderId);
        if (removed != null) {
            try {
                persist();
            } catch (RuntimeException failure) {
                map.put(bidderId, removed);
                throw failure;
            }
        }
    }

    @Override
    public long nextRegistrationOrder() {
        return sequence.incrementAndGet();
    }

    private void persist() {
        HashMap<String, HashMap<String, AutoBidConfig>> snapshot = new HashMap<>();
        byAuction.forEach((auctionId, map) -> {
            HashMap<String, AutoBidConfig> inner = new HashMap<>();
            map.forEach((bidderId, config) -> inner.put(bidderId, config.copy()));
            snapshot.put(auctionId, inner);
        });
        storage.save(FILE_NAME, snapshot);
    }
}
