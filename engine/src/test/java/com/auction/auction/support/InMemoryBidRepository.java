package com.auction.auction.support;

import com.auction.auction.repository.BidRepository;
import com.auction.common.model.Bid;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    @Override
    public void deleteByIds(String auctionId, Collection<String> bidIds) {
        List<Bid> bids = store.get(auctionId);
        if (bids != null && bidIds != null && !bidIds.isEmpty()) {
            Set<String> idSet = new HashSet<>(bidIds);
            bids.removeIf(bid -> idSet.contains(bid.getId()));
        }
    }

    @Override
    public List<Bid> findByBidderId(String bidderId) {
        List<Bid> result = new ArrayList<>();
        for (List<Bid> bids : store.values()) {
            for (Bid bid : bids) {
                if (bidderId.equals(bid.getBidderId())) {
                    result.add(bid);
                }
            }
        }
        return result;
    }
}
