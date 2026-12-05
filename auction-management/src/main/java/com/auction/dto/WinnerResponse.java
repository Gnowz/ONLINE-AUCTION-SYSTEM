package com.auction.dto;

import java.math.BigDecimal;

public record WinnerResponse(
        Long auctionId,
        boolean hasWinner,
        Long winnerId,
        BigDecimal winningPrice,
        String message) {}
