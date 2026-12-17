package com.auction.common.model;

import com.auction.common.enums.AuctionStatus;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

public class AuctionUpdate implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String auctionId;
    private final BigDecimal currentPrice;
    private final String leadingBidderId;
    private final AuctionStatus status;
    private final Instant updatedAt;

    public AuctionUpdate(String auctionId, BigDecimal currentPrice, String leadingBidderId,
                         AuctionStatus status, Instant updatedAt) {
        this.auctionId = auctionId;
        this.currentPrice = currentPrice;
        this.leadingBidderId = leadingBidderId;
        this.status = status;
        this.updatedAt = updatedAt;
    }

    public String getAuctionId() {
        return auctionId;
    }

    public BigDecimal getCurrentPrice() {
        return currentPrice;
    }

    public String getLeadingBidderId() {
        return leadingBidderId;
    }

    public AuctionStatus getStatus() {
        return status;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}