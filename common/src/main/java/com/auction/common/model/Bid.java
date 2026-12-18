package com.auction.common.model;

import com.auction.common.enums.BidType;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public class Bid implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String id;
    private final String auctionId;
    private final String bidderId;
    private final BigDecimal amount;
    private final Instant placedAt;
    private final BidType bidType;
    private final String requestId;

    public Bid(String auctionId, String bidderId, BigDecimal amount) {
        this(auctionId, bidderId, amount, Instant.now(), BidType.MANUAL, null);
    }

    public Bid(String auctionId, String bidderId, BigDecimal amount, Instant placedAt, BidType bidType) {
        this(auctionId, bidderId, amount, placedAt, bidType, null);
    }

    public Bid(String auctionId, String bidderId, BigDecimal amount,
               Instant placedAt, BidType bidType, String requestId) {
        this.id = UUID.randomUUID().toString();
        this.auctionId = auctionId;
        this.bidderId = bidderId;
        this.amount = amount;
        this.placedAt = placedAt != null ? placedAt : Instant.now();
        this.bidType = bidType != null ? bidType : BidType.MANUAL;
        this.requestId = requestId;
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

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getPlacedAt() {
        return placedAt;
    }

    public BidType getBidType() {
        return bidType != null ? bidType : BidType.MANUAL;
    }

    public boolean isAutoBid() {
        return getBidType() == BidType.AUTO;
    }

    public String getRequestId() {
        return requestId;
    }
}