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
    private BigDecimal startingPrice;
    private Instant originalEndTime;
    private Instant startTime;
    private Instant endTime;
    private AuctionStatus status;
    private BigDecimal currentPrice;
    private String leadingBidderId;
    private int extensionCount;

    public Auction(String itemId, String sellerId, BigDecimal startingPrice, BigDecimal minBidStep,
                   Instant startTime, Instant endTime) {
        this(UUID.randomUUID().toString(), itemId, sellerId, startingPrice, minBidStep,
                Instant.now(), startTime, endTime, endTime, AuctionStatus.OPEN,
                startingPrice, null, 0);
    }

    public Auction(String id, String itemId, String sellerId, BigDecimal startingPrice,
                   BigDecimal minBidStep, Instant createdAt, Instant startTime,
                   Instant endTime, Instant originalEndTime, AuctionStatus status,
                   BigDecimal currentPrice, String leadingBidderId, int extensionCount) {
        this.id = id;
        this.itemId = itemId;
        this.sellerId = sellerId;
        this.startingPrice = startingPrice;
        this.minBidStep = minBidStep;
        this.createdAt = createdAt;
        this.startTime = startTime;
        this.endTime = endTime;
        this.originalEndTime = originalEndTime != null ? originalEndTime : endTime;
        this.status = status;
        this.currentPrice = currentPrice;
        this.leadingBidderId = leadingBidderId;
        this.extensionCount = extensionCount;
    }

    public Auction copy() {
        return new Auction(
                id, itemId, sellerId, getStartingPrice(), minBidStep, createdAt,
                startTime, endTime, getOriginalEndTime(), status, currentPrice,
                leadingBidderId, extensionCount
        );
    }

    public void restoreFrom(Auction snapshot) {
        this.startingPrice = snapshot.getStartingPrice();
        this.originalEndTime = snapshot.getOriginalEndTime();
        this.startTime = snapshot.startTime;
        this.endTime = snapshot.endTime;
        this.status = snapshot.status;
        this.currentPrice = snapshot.currentPrice;
        this.leadingBidderId = snapshot.leadingBidderId;
        this.extensionCount = snapshot.extensionCount;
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

    public BigDecimal getStartingPrice() {
        return startingPrice != null ? startingPrice : currentPrice;
    }

    public void setStartingPrice(BigDecimal startingPrice) {
        this.startingPrice = startingPrice;
    }

    public BigDecimal getMinBidStep() {
        return minBidStep;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getOriginalEndTime() {
        return originalEndTime != null ? originalEndTime : endTime;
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

    public int getExtensionCount() {
        return extensionCount;
    }

    public void setExtensionCount(int extensionCount) {
        this.extensionCount = Math.max(0, extensionCount);
    }

    public void incrementExtensionCount() {
        this.extensionCount++;
    }
}