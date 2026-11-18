package com.auction.common.model;

import com.auction.common.enums.ItemType;

import java.math.BigDecimal;

public class Electronics extends Item {
    private static final long serialVersionUID = 1L;

    private String brand;
    private int warrantyMonths;

    public Electronics(String sellerId, String name, String description, BigDecimal startingPrice,
                       String brand, int warrantyMonths) {
        super(sellerId, name, description, startingPrice, ItemType.ELECTRONICS);
        this.brand = brand;
        this.warrantyMonths = warrantyMonths;
    }

    @Override
    public String describe() {
        return "Điện tử: " + getName() + " - Hãng " + brand + ", bảo hành " + warrantyMonths + " tháng";
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public int getWarrantyMonths() {
        return warrantyMonths;
    }

    public void setWarrantyMonths(int warrantyMonths) {
        this.warrantyMonths = warrantyMonths;
    }
}