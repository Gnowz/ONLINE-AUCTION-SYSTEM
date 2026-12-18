package com.auction.auction.repository;

import com.auction.common.model.AutoBidConfig;

import java.util.List;
import java.util.Optional;

public interface AutoBidRepository {
    AutoBidConfig save(AutoBidConfig config);

    Optional<AutoBidConfig> findByAuctionAndBidder(String auctionId, String bidderId);

    List<AutoBidConfig> findActiveByAuctionId(String auctionId);

    List<AutoBidConfig> findByBidderId(String bidderId);

    void delete(String auctionId, String bidderId);

    long nextRegistrationOrder();
}
