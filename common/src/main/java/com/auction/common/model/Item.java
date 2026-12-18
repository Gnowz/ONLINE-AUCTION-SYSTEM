package com.auction.common.model;

import com.auction.common.enums.ItemType;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public abstract class Item implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String id;
    private final String sellerId;
    private final ItemType type;
    private final Instant createdAt;
    private String name;
    private String description;
    private BigDecimal startingPrice;
    /** Optional Base64-encoded product image (JPEG/PNG/WebP), kept with the serialized item. */
    private String imageData;

    protected Item(String sellerId, String name, String description, BigDecimal startingPrice, ItemType type) {
        this.id = UUID.randomUUID().toString();
        this.sellerId = sellerId;
        this.name = name;
        this.description = description;
        this.startingPrice = startingPrice;
        this.type = type;
        this.createdAt = Instant.now();
    }

    public abstract String describe();

    public String getId() {
        return id;
    }

    public String getSellerId() {
        return sellerId;
    }

    public ItemType getType() {
        return type;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getImageData() { return imageData; }

    public void setImageData(String imageData) { this.imageData = imageData; }

    public BigDecimal getStartingPrice() {
        return startingPrice;
    }

    public void setStartingPrice(BigDecimal startingPrice) {
        this.startingPrice = startingPrice;
    }
}