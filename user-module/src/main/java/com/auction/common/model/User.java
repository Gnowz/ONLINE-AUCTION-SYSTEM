package com.auction.common.model;

import com.auction.common.enums.UserRole;

public abstract class User {
  private final int userId;
  private final String username;
  private final String password;
  private final UserRole role;

  protected User(int userId, String username, String password, UserRole role) {
    this.userId = userId;
    this.username = username;
    this.password = password;
    this.role = role;
  }

  public int getUserId() {
    return userId;
  }

  public String getUsername() {
    return username;
  }

  public UserRole getRole() {
    return role;
  }

  public boolean checkPassword(String password) {
    return this.password.equals(password);
  }

  public abstract void showRole();
}
