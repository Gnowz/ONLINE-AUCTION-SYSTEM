package com.auction.common.model;

import com.auction.common.enums.UserRole;

public class Admin extends User {
    private static final long serialVersionUID = 1L;

    public Admin(String username, String passwordHash, String email) {
        super(username, passwordHash, email, UserRole.ADMIN);
    }

    @Override
    public String getDisplayRole() {
        return "Quản trị viên";
    }
}