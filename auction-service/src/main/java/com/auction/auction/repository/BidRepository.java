package com.auction.auction.repository;

import com.auction.common.model.Bid;

import java.util.List;

public interface BidRepository {
    Bid save(Bid bid);

    List<Bid> findByAuctionId(String auctionId);
}