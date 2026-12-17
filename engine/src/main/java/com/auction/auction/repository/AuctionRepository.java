package com.auction.auction.repository;

import com.auction.common.enums.AuctionStatus;
import com.auction.common.model.Auction;

import java.util.List;
import java.util.Optional;

public interface AuctionRepository {
    Auction save(Auction auction);

    Optional<Auction> findById(String id);

    List<Auction> findAll();

    List<Auction> findByStatus(AuctionStatus status);
}