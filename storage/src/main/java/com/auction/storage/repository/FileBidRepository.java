package com.auction.storage.repository;

import com.auction.auction.repository.BidRepository;
import com.auction.common.model.Bid;
import com.auction.storage.file.FileStorageService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class FileBidRepository implements BidRepository {
    private static final String FILE_NAME = "bids.dat";

    private final FileStorageService storage;
    private final Map<String, List<Bid>> bidsByAuction = new ConcurrentHashMap<>();

    public FileBidRepository(FileStorageService storage) {
        this.storage = Objects.requireNonNull(storage);
        storage.<HashMap<String, ArrayList<Bid>>>load(FILE_NAME).ifPresent(loaded ->
                loaded.forEach((auctionId, bids) ->
                        bidsByAuction.put(auctionId, new CopyOnWriteArrayList<>(bids))));
    }

    @Override
    public synchronized Bid save(Bid bid) {
        bidsByAuction.computeIfAbsent(bid.getAuctionId(), id -> new CopyOnWriteArrayList<>()).add(bid);
        persist();
        return bid;
    }

    @Override
    public List<Bid> findByAuctionId(String auctionId) {
        return new ArrayList<>(bidsByAuction.getOrDefault(auctionId, List.of()));
    }

    private void persist() {
        HashMap<String, ArrayList<Bid>> snapshot = new HashMap<>();
        bidsByAuction.forEach((auctionId, bids) -> snapshot.put(auctionId, new ArrayList<>(bids)));
        storage.save(FILE_NAME, snapshot);
    }
}