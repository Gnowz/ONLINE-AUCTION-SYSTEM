package com.auction.common.model;

import static org.junit.jupiter.api.Assertions.*;

import com.auction.common.enums.UserRole;
import com.auction.common.factory.AdminFactory;
import org.junit.jupiter.api.Test;

class AdminTest {
  @Test
  void factoryCreatesAdminWithExpectedRoleAndPasswordValidation() {
    User user = new AdminFactory().createUser(7, "sample", "Password123");
    assertTrue(user instanceof Admin);
    assertEquals(7, user.getUserId());
    assertEquals("sample", user.getUsername());
    assertEquals(UserRole.ADMIN, user.getRole());
    assertTrue(user.checkPassword("Password123"));
    assertFalse(user.checkPassword("wrong-password"));
  }
}
