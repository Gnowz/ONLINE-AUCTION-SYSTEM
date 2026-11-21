package com.auction.common.model;

import static org.junit.jupiter.api.Assertions.*;

import com.auction.common.enums.UserRole;
import com.auction.common.factory.SellerFactory;
import org.junit.jupiter.api.Test;

class SellerTest {
  @Test
  void factoryCreatesSellerWithExpectedRoleAndPasswordValidation() {
    User user = new SellerFactory().createUser(7, "sample", "Password123");
    assertTrue(user instanceof Seller);
    assertEquals(7, user.getUserId());
    assertEquals("sample", user.getUsername());
    assertEquals(UserRole.SELLER, user.getRole());
    assertTrue(user.checkPassword("Password123"));
    assertFalse(user.checkPassword("wrong-password"));
  }
}
