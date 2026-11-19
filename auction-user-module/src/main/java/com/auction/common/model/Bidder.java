package com.auction.common.model;

import com.auction.common.enums.UserRole;

public class Bidder extends User {
  public Bidder(int userId, String username, String password) {
    super(userId, username, password, UserRole.BIDDER);
  }

  @Override
  public void showRole() {
    System.out.println("Role: Bidder");
  }
}
