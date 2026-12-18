package com.auction.common.model;

import com.auction.common.enums.ItemType;

import java.math.BigDecimal;

public class Art extends Item {
    private static final long serialVersionUID = 1L;

    private String artist;
    private int creationYear;

    public Art(String sellerId, String name, String description, BigDecimal startingPrice,
               String artist, int creationYear) {
        super(sellerId, name, description, startingPrice, ItemType.ART);
        this.artist = artist;
        this.creationYear = creationYear;
    }

    @Override
    public String describe() {
        return "Nghệ thuật: " + getName() + " - Tác giả " + artist + ", năm " + creationYear;
    }

    public String getArtist() {
        return artist;
    }

    public void setArtist(String artist) {
        this.artist = artist;
    }

    public int getCreationYear() {
        return creationYear;
    }

    public void setCreationYear(int creationYear) {
        this.creationYear = creationYear;
    }
}