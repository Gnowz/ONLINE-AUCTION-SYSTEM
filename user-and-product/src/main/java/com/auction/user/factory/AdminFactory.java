package com.auction.user.factory;

import com.auction.common.model.Admin;
import com.auction.common.model.User;

public final class AdminFactory extends UserFactory {
    @Override
    public User createUser(String username, String passwordHash, String email, String shopName) {
        return new Admin(username, passwordHash, email);
    }
}
