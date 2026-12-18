package com.auction.auction.repository;

import com.auction.common.model.Bid;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public interface BidRepository {
    Bid save(Bid bid);

    List<Bid> findByAuctionId(String auctionId);

    default List<Bid> saveAll(List<Bid> bids) {
        List<Bid> saved = new ArrayList<>(bids.size());
        for (Bid bid : bids) {
            saved.add(save(bid));
        }
        return saved;
    }

    /** Removes specific bids during atomic rollback if a subsequent persistence step fails. */
    default void deleteByIds(String auctionId, Collection<String> bidIds) {
        // Optional override for transactional repositories.
    }

    default List<Bid> findByBidderId(String bidderId) {
        return List.of();
    }
}