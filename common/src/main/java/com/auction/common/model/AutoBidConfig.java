package com.auction.common.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Private automatic (proxy) bidding configuration for one bidder on one auction.
 * Never serialize this object directly into public broadcast payloads or logs.
 */
public class AutoBidConfig implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String id;
    private final String auctionId;
    private final String bidderId;
    private BigDecimal maxAmount;
    private long registrationOrder;
    private final Instant createdAt;
    private Instant updatedAt;
    private boolean active;

    public AutoBidConfig(String auctionId, String bidderId, BigDecimal maxAmount,
                         long registrationOrder, Instant timestamp) {
        this(UUID.randomUUID().toString(), auctionId, bidderId, maxAmount,
                registrationOrder, timestamp, timestamp, true);
    }

    public AutoBidConfig(String id, String auctionId, String bidderId, BigDecimal maxAmount,
                         long registrationOrder, Instant createdAt, Instant updatedAt, boolean active) {
        this.id = Objects.requireNonNull(id, "id");
        this.auctionId = Objects.requireNonNull(auctionId, "auctionId");
        this.bidderId = Objects.requireNonNull(bidderId, "bidderId");
        this.maxAmount = Objects.requireNonNull(maxAmount, "maxAmount");
        this.registrationOrder = registrationOrder;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        this.active = active;
    }

    public AutoBidConfig copy() {
        return new AutoBidConfig(id, auctionId, bidderId, maxAmount,
                registrationOrder, createdAt, updatedAt, active);
    }

    public String getId() {
        return id;
    }

    public String getAuctionId() {
        return auctionId;
    }

    public String getBidderId() {
        return bidderId;
    }

    public BigDecimal getMaxAmount() {
        return maxAmount;
    }

    public void setMaxAmount(BigDecimal maxAmount) {
        this.maxAmount = Objects.requireNonNull(maxAmount);
    }

    public long getRegistrationOrder() {
        return registrationOrder;
    }

    public void setRegistrationOrder(long registrationOrder) {
        this.registrationOrder = registrationOrder;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = Objects.requireNonNull(updatedAt);
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public String toString() {
        return "AutoBidConfig{id=" + id
                + ", auctionId=" + auctionId
                + ", bidderId=" + bidderId
                + ", maxAmount=[REDACTED]"
                + ", registrationOrder=" + registrationOrder
                + ", active=" + active + "}";
    }
}
