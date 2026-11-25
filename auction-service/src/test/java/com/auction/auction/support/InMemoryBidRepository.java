package com.auction.auction.support;

import com.auction.auction.repository.BidRepository;
import com.auction.common.model.Bid;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class InMemoryBidRepository implements BidRepository {
    private final Map<String, List<Bid>> store = new ConcurrentHashMap<>();

    @Override
    public Bid save(Bid bid) {
        store.computeIfAbsent(bid.getAuctionId(), id -> new CopyOnWriteArrayList<>()).add(bid);
        return bid;
    }

    @Override
    public List<Bid> findByAuctionId(String auctionId) {
        return new ArrayList<>(store.getOrDefault(auctionId, List.of()));
    }
}