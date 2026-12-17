package com.auction.common.model;

import com.auction.common.enums.UserRole;

public class Seller extends User {
    private static final long serialVersionUID = 1L;

    private String shopName;

    public Seller(String username, String passwordHash, String email, String shopName) {
        super(username, passwordHash, email, UserRole.SELLER);
        this.shopName = shopName;
    }

    @Override
    public String getDisplayRole() {
        return "Người bán";
    }

    public String getShopName() {
        return shopName;
    }

    public void setShopName(String shopName) {
        this.shopName = shopName;
    }
}