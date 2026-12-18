package com.auction.auction.repository;

import com.auction.common.model.AutoBidConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe default in-memory implementation of {@link AutoBidRepository}, used when
 * {@code BidService} is constructed via legacy convenience constructors in unit tests.
 */
public class DefaultInMemoryAutoBidRepository implements AutoBidRepository {
    private final Map<String, Map<String, AutoBidConfig>> byAuction = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong(0L);

    @Override
    public AutoBidConfig save(AutoBidConfig config) {
        byAuction.computeIfAbsent(config.getAuctionId(), id -> new ConcurrentHashMap<>())
                .put(config.getBidderId(), config.copy());
        return config.copy();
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
    public void delete(String auctionId, String bidderId) {
        Map<String, AutoBidConfig> map = byAuction.get(auctionId);
        if (map != null) {
            map.remove(bidderId);
        }
    }

    @Override
    public long nextRegistrationOrder() {
        return sequence.incrementAndGet();
    }
}
