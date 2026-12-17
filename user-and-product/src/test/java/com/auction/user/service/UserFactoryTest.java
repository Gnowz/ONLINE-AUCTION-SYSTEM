package com.auction.user.service;

import static org.junit.jupiter.api.Assertions.*;

import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.Bidder;
import com.auction.common.model.Seller;
import com.auction.user.factory.AdminFactory;
import com.auction.user.factory.BidderFactory;
import com.auction.user.factory.SellerFactory;
import org.junit.jupiter.api.Test;

class UserFactoryTest {
    @Test void createsCanonicalUserSubtypes() {
        assertEquals(UserRole.ADMIN,
                new AdminFactory().createUser("admin", "hash", "a@example.com", null).getRole());
        assertTrue(new BidderFactory().createUser("buyer", "hash", "b@example.com", null) instanceof Bidder);
        assertTrue(new SellerFactory().createUser("seller", "hash", "s@example.com", "Shop") instanceof Seller);
    }
}
