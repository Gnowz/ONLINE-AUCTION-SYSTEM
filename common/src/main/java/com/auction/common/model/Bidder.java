package com.auction.common.model;

import com.auction.common.enums.UserRole;

import java.math.BigDecimal;

public class Bidder extends User {
    private static final long serialVersionUID = 1L;

    private BigDecimal balance;

    public Bidder(String username, String passwordHash, String email) {
        super(username, passwordHash, email, UserRole.BIDDER);
        this.balance = BigDecimal.ZERO;
    }

    @Override
    public String getDisplayRole() {
        return "Người đấu giá";
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }
}