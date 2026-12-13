package com.auction.service;

import static org.junit.jupiter.api.Assertions.*;

import com.auction.common.enums.UserRole;
import com.auction.common.enums.UserAction;
import com.auction.common.factory.AdminFactory;
import com.auction.common.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserManagerTest {
  private UserManager userManager;

  @BeforeEach
  void setUp() {
    userManager = new UserManager(new AdminFactory().createUser(1, "admin", "AdminPass123"));
  }

  @Test
  void registersBidderAndSellerButRejectsDuplicateAndAdminSelfRegistration() {
    assertTrue(userManager.registerUser("buyer", "BidderPass1", UserRole.BIDDER));
    assertTrue(userManager.registerUser("seller", "SellerPass1", UserRole.SELLER));
    assertFalse(userManager.registerUser("BUYER", "AnotherPass1", UserRole.BIDDER));
    assertFalse(userManager.registerUser("root", "AdminPass123", UserRole.ADMIN));
    assertFalse(userManager.registerUser("short", "123", UserRole.SELLER));
  }

  @Test
  void authenticatesPasswordAndLogout() {
    userManager.registerUser("buyer", "BidderPass1", UserRole.BIDDER);
    assertFalse(userManager.login("buyer", "wrong-pass"));
    assertTrue(userManager.login("buyer", "BidderPass1"));
    assertNotNull(userManager.getCurrentUser());
    userManager.logout();
    assertNull(userManager.getCurrentUser());
  }

  @Test
  void appliesRolePermissionsAndProtectsAdminAccount() {
    userManager.registerUser("seller", "SellerPass1", UserRole.SELLER);
    userManager.login("seller", "SellerPass1");
    assertTrue(userManager.canPerform(UserAction.MANAGE_PRODUCTS));
    assertFalse(userManager.canPerform(UserAction.VIEW_USERS));
    userManager.logout();
    userManager.login("admin", "AdminPass123");
    assertTrue(userManager.canPerform(UserAction.VIEW_USERS));
    assertFalse(userManager.deleteUser(1));
  }

  @Test
  void userCanUpdateOwnProfileAndPassword() {
    userManager.registerUser("buyer", "BidderPass1", UserRole.BIDDER);
    User buyer = userManager.findUserByUsername("buyer");
    userManager.login("buyer", "BidderPass1");
    assertTrue(userManager.updateUserProfile(buyer.getUserId(), "buyer2", "buyer@example.com"));
    assertTrue(userManager.changePassword(buyer.getUserId(), "NewPass123"));
    userManager.logout();
    assertTrue(userManager.login("buyer2", "NewPass123"));
  }

  @Test
  void onlyAdminCanDeleteRegularUsers() {
    userManager.registerUser("buyer", "BidderPass1", UserRole.BIDDER);
    userManager.login("admin", "AdminPass123");
    User buyer = userManager.findUserByUsername("buyer");
    assertTrue(userManager.deleteUser(buyer.getUserId()));
    assertNull(userManager.findUserById(buyer.getUserId()));
  }
}
