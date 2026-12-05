package com.auction.dto;

import com.auction.model.Auction;
import com.auction.model.AuctionStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AuctionResponse(
        Long id,
        Long productId,
        String productName,
        BigDecimal startingPrice,
        BigDecimal bidIncrement,
        BigDecimal currentPrice,
        LocalDateTime startTime,
        LocalDateTime endTime,
        AuctionStatus status,
        Long winnerId,
        BigDecimal winningPrice,
        LocalDateTime closedAt) {

    public static AuctionResponse from(Auction a) {
        return new AuctionResponse(
                a.getId(), a.getProduct().getId(), a.getProduct().getName(),
                a.getStartingPrice(), a.getBidIncrement(), a.getCurrentPrice(),
                a.getStartTime(), a.getEndTime(), a.getStatus(),
                a.getWinnerId(), a.getWinningPrice(), a.getClosedAt());
    }
}
