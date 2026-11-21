package com.auction.server.service;

import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.Bidder;
import com.auction.common.model.Seller;
import com.auction.common.model.User;
import java.util.ArrayList;
import java.util.List;

public class UserManager {
  private final List<User> users;
  private User currentUser;
  private int nextUserId;

  public UserManager() {
    users = new ArrayList<>();
    currentUser = null;
    nextUserId = 1;
  }

  // Starts with a trusted administrator supplied by the server.
  public UserManager(Admin admin) {
    this();
    if (admin.getUserId() < 1 || admin.getUserId() == Integer.MAX_VALUE) {
      throw new IllegalArgumentException("Invalid administrator ID.");
    }
    users.add(admin);
    nextUserId = admin.getUserId() + 1;
  }

  public User findUserByUsername(String username) {
    for (User user : users) {
      if (user.getUsername().equals(username)) {
        return user;
      }
    }
    return null;
  }

  public User findUserById(int userId) {
    for (User user : users) {
      if (user.getUserId() == userId) {
        return user;
      }
    }
    return null;
  }

  public boolean registerUser(String username, String password, UserRole role) {
    if (username == null || username.trim().isEmpty() || password == null || password.isEmpty() || role == null) {
      return false;
    }

    if (findUserByUsername(username) != null) {
      return false;
    }

    User newUser;

    if (role == UserRole.BIDDER) {
      newUser = new Bidder(nextUserId, username, password);
    } else if (role == UserRole.SELLER) {
      newUser = new Seller(nextUserId, username, password);
    } else {
      return false;
    }

    users.add(newUser);
    nextUserId++;
    return true;
  }

  public boolean login(String username, String password) {
    if (currentUser != null) {
      return false;
    }

    User user = findUserByUsername(username);

    if (user != null && user.checkPassword(password)) {
      currentUser = user;
      return true;
    }

    return false;
  }

  public void logout() {
    currentUser = null;
  }

  public User getCurrentUser() {
    return currentUser;
  }

  public void showAllUsers() {
    if (currentUser == null || currentUser.getRole() != UserRole.ADMIN) {
      System.out.println("Access denied. Admin only.");
      return;
    }

    for (User user : users) {
      System.out.println("ID: " + user.getUserId() + " | Username: " + user.getUsername() + " | Role: " + user.getRole());
    }
  }
}
