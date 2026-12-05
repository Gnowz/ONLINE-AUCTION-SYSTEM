package com.auction.repository;

import com.auction.model.Bid;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BidRepository extends JpaRepository<Bid, Long> {

    /** Bid thang: gia cao nhat; neu bang gia thi ai dat truoc thang. */
    Optional<Bid> findFirstByAuctionIdOrderByAmountDescCreatedAtAsc(Long auctionId);

    long countByAuctionId(Long auctionId);
}
