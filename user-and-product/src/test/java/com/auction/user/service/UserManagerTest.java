package com.auction.user.service;

import static org.junit.jupiter.api.Assertions.*;

import com.auction.user.enums.UserAction;
import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserManagerTest {
    private UserManager manager;
    private User admin;

    @BeforeEach void setUp() {
        PasswordHasher hasher = new PasswordHasher();
        admin = new Admin("admin", hasher.hashPassword("AdminPass123"), "admin@example.com");
        manager = new UserManager((Admin) admin);
    }

    @Test void registersRolesAndRejectsInvalidOrDuplicateAccounts() {
        assertTrue(manager.registerBidder("buyer", "BidderPass1", "buyer@example.com"));
        assertTrue(manager.registerSeller("seller", "SellerPass1", "seller@example.com", "Seller Shop"));
        assertFalse(manager.registerBidder("BUYER", "AnotherPass1", "other@example.com"));
        assertFalse(manager.registerUser("root", "AdminPass123", "root@example.com", UserRole.ADMIN));
        assertFalse(manager.registerBidder("short", "123", "s@example.com"));
    }

    @Test void authenticatesWithoutStoringGlobalCurrentUser() {
        assertTrue(manager.registerBidder("buyer", "BidderPass1", "buyer@example.com"));
        assertNotNull(manager.authenticate("buyer", "BidderPass1"));
        assertNull(manager.authenticate("buyer", "wrong-password"));
        assertNotNull(manager.authenticate("admin", "AdminPass123"));
    }

    @Test void usesUuidStringIdsAndAppliesRolePermissions() {
        assertTrue(manager.registerSeller("seller", "SellerPass1", "seller@example.com", "Shop"));
        User seller = manager.findUserByUsername("seller");
        assertNotNull(seller.getId());
        assertTrue(manager.canPerform(seller.getId(), UserAction.MANAGE_PRODUCTS));
        assertFalse(manager.canPerform(seller.getId(), UserAction.VIEW_USERS));
        assertTrue(manager.canPerform(admin.getId(), UserAction.VIEW_USERS));
    }

    @Test void updatesOwnProfileAndChangesPasswordOnlyAfterCurrentPasswordCheck() {
        assertTrue(manager.registerBidder("buyer", "BidderPass1", "buyer@example.com"));
        User buyer = manager.findUserByUsername("buyer");
        assertTrue(manager.updateUserProfile(buyer.getId(), buyer.getId(), "buyer2", "buyer2@example.com"));
        assertFalse(manager.changePassword(buyer.getId(), buyer.getId(), "wrong", "NewPass123"));
        assertTrue(manager.changePassword(buyer.getId(), buyer.getId(), "BidderPass1", "NewPass123"));
        assertNotNull(manager.authenticate("buyer2", "NewPass123"));
    }

    @Test void onlyAdminCanListAndDeleteRegularUsers() {
        assertTrue(manager.registerBidder("buyer", "BidderPass1", "buyer@example.com"));
        User buyer = manager.findUserByUsername("buyer");
        assertThrows(SecurityException.class, () -> manager.getAllUsers(buyer.getId()));
        assertEquals(2, manager.getAllUsers(admin.getId()).size());
        assertFalse(manager.deleteUser(buyer.getId(), admin.getId()));
        assertTrue(manager.deleteUser(admin.getId(), buyer.getId()));
        assertNull(manager.findUserById(buyer.getId()));
    }
}
