package com.auction.user.service;

import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.Bidder;
import com.auction.common.model.Seller;
import com.auction.common.model.User;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserManagerTest {
    private final UserManager userManager = new UserManager();

    @Test
    void registersBidder() {
        assertTrue(userManager.registerBidder("bidder1", "password1", "bidder@example.com"));

        User user = userManager.findUserByUsername("BIDDER1");
        assertNotNull(user);
        assertTrue(user instanceof Bidder);
        assertEquals(UserRole.BIDDER, user.getRole());
        assertFalse("password1".equals(user.getPasswordHash()));
    }

    @Test
    void registersSellerWithShopName() {
        assertTrue(userManager.registerSeller(
                "seller1", "password1", "seller@example.com", "Seller Shop"));

        User user = userManager.findUserByUsername("seller1");
        assertTrue(user instanceof Seller);
        assertEquals("Seller Shop", ((Seller) user).getShopName());
    }

    @Test
    void rejectsDuplicateUsernamesIgnoringCase() {
        assertTrue(userManager.registerBidder("bidder1", "password1", "one@example.com"));

        assertFalse(userManager.registerBidder("BIDDER1", "password2", "two@example.com"));
    }

    @Test
    void rejectsInvalidRegistrationAndPublicAdminRegistration() {
        assertFalse(userManager.registerBidder("x", "password1", "valid@example.com"));
        assertFalse(userManager.registerBidder("bidder1", "short", "valid@example.com"));
        assertFalse(userManager.registerBidder("bidder1", "password1", "not-an-email"));
        assertFalse(userManager.registerUser(
                "seller1", "password1", "seller@example.com", UserRole.SELLER));
        assertFalse(userManager.registerSeller(
                "seller1", "password1", "seller@example.com", " "));
        assertFalse(userManager.registerUser(
                "admin1", "password1", "admin@example.com", UserRole.ADMIN));
        assertNull(userManager.findUserByUsername("admin1"));
    }

    @Test
    void authenticatesAndRejectsIncorrectPassword() {
        userManager.registerBidder("bidder1", "password1", "bidder@example.com");

        assertFalse(userManager.login("bidder1", "wrong-password"));
        assertTrue(userManager.login("bidder1", "password1"));
    }

    @Test
    void rejectsLoginWhenAlreadyLoggedInAndSupportsLogout() {
        userManager.registerBidder("bidder1", "password1", "bidder@example.com");
        userManager.registerBidder("bidder2", "password2", "other@example.com");

        assertTrue(userManager.login("bidder1", "password1"));
        assertFalse(userManager.login("bidder2", "password2"));
        assertEquals("bidder1", userManager.getCurrentUser().getUsername());
        userManager.logout();
        assertNull(userManager.getCurrentUser());
        assertTrue(userManager.login("bidder2", "password2"));
    }

    @Test
    void findsUsersByUsernameAndUuid() {
        userManager.registerBidder("bidder1", "password1", "bidder@example.com");
        User user = userManager.findUserByUsername("bidder1");

        assertNotNull(user);
        assertEquals(user, userManager.findUserById(user.getId()));
        assertNull(userManager.findUserById("not-a-uuid"));
    }

    @Test
    void restrictsUserListingToAdministratorsAndReturnsImmutableSnapshot() {
        userManager.registerBidder("bidder1", "password1", "bidder@example.com");
        assertThrows(SecurityException.class, userManager::getAllUsers);

        Admin admin = new Admin("admin1", new PasswordHasher().hashPassword("admin-pass1"),
                "admin@example.com");
        UserManager administratorManager = new UserManager(admin);
        administratorManager.registerBidder("bidder1", "password1", "bidder@example.com");
        assertTrue(administratorManager.login("admin1", "admin-pass1"));

        List<User> users = administratorManager.getAllUsers();
        assertEquals(2, users.size());
        assertThrows(UnsupportedOperationException.class, users::clear);
        administratorManager.registerBidder("bidder2", "password2", "other@example.com");
        assertEquals(2, users.size());
    }

    @Test
    void rejectsAdministratorSeedWithPlaintextPassword() {
        assertThrows(IllegalArgumentException.class, () ->
                new UserManager(new Admin("admin1", "plaintext", "admin@example.com")));
    }
}
