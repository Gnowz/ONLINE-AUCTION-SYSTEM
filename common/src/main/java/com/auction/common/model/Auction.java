package com.auction.common.model;

import com.auction.common.enums.AuctionStatus;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class Auction implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String id;
    private final String itemId;
    private final String sellerId;
    private final BigDecimal minBidStep;
    private final Instant createdAt;
    private Instant startTime;
    private Instant endTime;
    private AuctionStatus status;
    private BigDecimal currentPrice;
    private String leadingBidderId;

    public Auction(String itemId, String sellerId, BigDecimal startingPrice, BigDecimal minBidStep,
                   Instant startTime, Instant endTime) {
        this.id = UUID.randomUUID().toString();
        this.itemId = itemId;
        this.sellerId = sellerId;
        this.currentPrice = startingPrice;
        this.minBidStep = minBidStep;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = AuctionStatus.OPEN;
        this.createdAt = Instant.now();
    }

    public String getId() {
        return id;
    }

    public String getItemId() {
        return itemId;
    }

    public String getSellerId() {
        return sellerId;
    }

    public BigDecimal getMinBidStep() {
        return minBidStep;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public void setStartTime(Instant startTime) {
        this.startTime = startTime;
    }

    public Instant getEndTime() {
        return endTime;
    }

    public void setEndTime(Instant endTime) {
        this.endTime = endTime;
    }

    public AuctionStatus getStatus() {
        return status;
    }

    public void setStatus(AuctionStatus status) {
        this.status = status;
    }

    public BigDecimal getCurrentPrice() {
        return currentPrice;
    }

    public void setCurrentPrice(BigDecimal currentPrice) {
        this.currentPrice = currentPrice;
    }

    public String getLeadingBidderId() {
        return leadingBidderId;
    }

    public void setLeadingBidderId(String leadingBidderId) {
        this.leadingBidderId = leadingBidderId;
    }
}