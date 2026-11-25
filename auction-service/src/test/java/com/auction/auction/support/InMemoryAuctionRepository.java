package com.auction.auction.support;

import com.auction.auction.repository.AuctionRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.model.Auction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class InMemoryAuctionRepository implements AuctionRepository {
    private final Map<String, Auction> store = new ConcurrentHashMap<>();

    @Override
    public Auction save(Auction auction) {
        store.put(auction.getId(), auction);
        return auction;
    }

    @Override
    public Optional<Auction> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<Auction> findAll() {
        return new ArrayList<>(store.values());
    }

    @Override
    public List<Auction> findByStatus(AuctionStatus status) {
        return store.values().stream()
                .filter(auction -> auction.getStatus() == status)
                .collect(Collectors.toList());
    }
}