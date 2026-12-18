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
    private final Instant endTime;
    private final boolean extended;
    private final int extensionCount;
    private final boolean autoBidTriggered;

    public AuctionUpdate(String auctionId, BigDecimal currentPrice, String leadingBidderId,
                         AuctionStatus status, Instant updatedAt) {
        this(auctionId, currentPrice, leadingBidderId, status, updatedAt, null, false, 0, false);
    }

    public AuctionUpdate(String auctionId, BigDecimal currentPrice, String leadingBidderId,
                         AuctionStatus status, Instant updatedAt, Instant endTime,
                         boolean extended, int extensionCount, boolean autoBidTriggered) {
        this.auctionId = auctionId;
        this.currentPrice = currentPrice;
        this.leadingBidderId = leadingBidderId;
        this.status = status;
        this.updatedAt = updatedAt;
        this.endTime = endTime;
        this.extended = extended;
        this.extensionCount = extensionCount;
        this.autoBidTriggered = autoBidTriggered;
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

    public Instant getEndTime() {
        return endTime;
    }

    public boolean isExtended() {
        return extended;
    }

    public int getExtensionCount() {
        return extensionCount;
    }

    public boolean isAutoBidTriggered() {
        return autoBidTriggered;
    }
}