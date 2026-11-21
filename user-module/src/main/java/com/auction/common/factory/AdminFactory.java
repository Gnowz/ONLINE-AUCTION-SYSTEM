package com.auction.common.factory;

import com.auction.common.model.Admin;

public class AdminFactory extends UserFactory {
  public Admin createUser(int userId, String username, String password) {
    return new Admin(userId, username, password);
  }
}
