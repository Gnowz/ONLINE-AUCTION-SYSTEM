package com.auction.common.model;

import com.auction.common.enums.UserRole;

public class Seller extends User {
  public Seller(int userId, String username, String password) {
    super(userId, username, password, UserRole.SELLER);
  }

  @Override
  public void showRole() {
    System.out.println("Role: Seller");
  }
}
