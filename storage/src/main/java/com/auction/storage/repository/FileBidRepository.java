package com.auction.storage.repository;

import com.auction.auction.repository.BidRepository;
import com.auction.common.model.Bid;
import com.auction.storage.file.FileStorageService;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class FileBidRepository implements BidRepository {
    private static final String FILE_NAME = "bids.dat";
    private final FileStorageService storage;
    private final Map<String, List<Bid>> bidsByAuction = new ConcurrentHashMap<>();

    public FileBidRepository(FileStorageService storage) {
        this.storage = Objects.requireNonNull(storage);
        storage.<HashMap<String, ArrayList<Bid>>>load(FILE_NAME).ifPresent(loaded ->
                loaded.forEach((id, bids) -> bidsByAuction.put(id, new CopyOnWriteArrayList<>(bids))));
    }

    @Override
    public synchronized Bid save(Bid bid) {
        List<Bid> list = bidsByAuction.computeIfAbsent(bid.getAuctionId(), id -> new CopyOnWriteArrayList<>());
        list.add(bid);
        try {
            persist();
            return bid;
        } catch (RuntimeException failure) {
            list.removeIf(item -> item.getId().equals(bid.getId()));
            throw failure;
        }
    }

    @Override
    public List<Bid> findByAuctionId(String auctionId) {
        return new ArrayList<>(bidsByAuction.getOrDefault(auctionId, List.of()));
    }

    @Override
    public synchronized void deleteByIds(String auctionId, Collection<String> bidIds) {
        if (bidIds == null || bidIds.isEmpty()) {
            return;
        }
        List<Bid> list = bidsByAuction.get(auctionId);
        if (list == null) {
            return;
        }
        Set<String> targets = new HashSet<>(bidIds);
        if (list.removeIf(bid -> targets.contains(bid.getId()))) {
            persist();
        }
    }

    @Override
    public List<Bid> findByBidderId(String bidderId) {
        List<Bid> result = new ArrayList<>();
        for (List<Bid> bids : bidsByAuction.values()) {
            for (Bid bid : bids) {
                if (bidderId.equals(bid.getBidderId())) {
                    result.add(bid);
                }
            }
        }
        return result;
    }

    private void persist() {
        HashMap<String, ArrayList<Bid>> snapshot = new HashMap<>();
        bidsByAuction.forEach((id, bids) -> snapshot.put(id, new ArrayList<>(bids)));
        storage.save(FILE_NAME, snapshot);
    }
}
