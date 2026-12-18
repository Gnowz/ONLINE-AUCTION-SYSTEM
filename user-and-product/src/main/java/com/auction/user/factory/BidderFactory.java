package com.auction.user.factory;

import com.auction.common.model.Bidder;
import com.auction.common.model.User;

public final class BidderFactory extends UserFactory {
    @Override
    public User createUser(String username, String passwordHash, String email, String shopName) {
        return new Bidder(username, passwordHash, email);
    }
}
