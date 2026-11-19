package com.auction.common.model;

import com.auction.common.enums.UserRole;

public class Admin extends User {
  public Admin(int userId, String username, String password) {
    super(userId, username, password, UserRole.ADMIN);
  }

  @Override
  public void showRole() {
    System.out.println("Role: Admin");
  }
}
