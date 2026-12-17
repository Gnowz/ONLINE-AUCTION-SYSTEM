package com.auction.user.factory;

import com.auction.common.model.Seller;
import com.auction.common.model.User;

public final class SellerFactory extends UserFactory {
    @Override
    public User createUser(String username, String passwordHash, String email, String shopName) {
        return new Seller(username, passwordHash, email, shopName);
    }
}
