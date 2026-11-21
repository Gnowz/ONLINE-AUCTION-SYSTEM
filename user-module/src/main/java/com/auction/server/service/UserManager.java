package com.auction.server.service;

import com.auction.common.enums.UserRole;
import com.auction.common.enums.UserAction;
import com.auction.common.factory.AdminFactory;
import com.auction.common.factory.BidderFactory;
import com.auction.common.factory.SellerFactory;
import com.auction.common.model.Admin;
import com.auction.common.model.User;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class UserManager {
  private final List<User> users = new ArrayList<>();
  private User currentUser;
  private int nextUserId = 1;

  public UserManager() {}

  public UserManager(String adminUsername, String adminPassword) {
    this(new AdminFactory().createUser(1, adminUsername, adminPassword));
  }

  public UserManager(Admin admin) {
    if (admin == null || admin.getUserId() < 1 || admin.getUserId() == Integer.MAX_VALUE) {
      throw new IllegalArgumentException("A valid administrator is required.");
    }
    users.add(admin);
    nextUserId = admin.getUserId() + 1;
  }

  public User findUserByUsername(String username) {
    if (username == null) return null;
    for (User user : users) {
      if (user.getUsername().equalsIgnoreCase(username.trim())) return user;
    }
    return null;
  }

  public User findUserById(int userId) {
    for (User user : users) {
      if (user.getUserId() == userId) return user;
    }
    return null;
  }

  public boolean registerUser(String username, String password, UserRole role) {
    if (username == null || username.trim().isEmpty() || password == null
        || password.length() < 8 || role == null || role == UserRole.ADMIN
        || findUserByUsername(username) != null || nextUserId == Integer.MAX_VALUE) {
      return false;
    }
    User user;
    if (role == UserRole.BIDDER) {
      user = new BidderFactory().createUser(nextUserId, username.trim(), password);
    } else {
      user = new SellerFactory().createUser(nextUserId, username.trim(), password);
    }
    users.add(user);
    nextUserId++;
    return true;
  }

  public boolean login(String username, String password) {
    if (currentUser != null || password == null) return false;
    User user = findUserByUsername(username);
    if (user == null || !user.checkPassword(password)) return false;
    currentUser = user;
    return true;
  }

  public void logout() {
    currentUser = null;
  }

  public User getCurrentUser() {
    return currentUser;
  }

  public boolean canPerform(UserAction action) {
    if (currentUser == null || action == null) return false;
    if (currentUser.getRole() == UserRole.ADMIN) return true;
    if (currentUser.getRole() == UserRole.SELLER) {
      return action == UserAction.MANAGE_PRODUCTS;
    }
    return false;
  }

  public List<User> getAllUsers() {
    if (!canPerform(UserAction.VIEW_USERS)) return Collections.emptyList();
    return Collections.unmodifiableList(new ArrayList<>(users));
  }

  public boolean updateUserProfile(int userId, String username, String email) {
    User target = findUserById(userId);
    if (target == null || username == null || username.trim().isEmpty()) return false;
    boolean isSelf = currentUser != null && currentUser.getUserId() == userId;
    if (!isSelf && !canPerform(UserAction.UPDATE_USER)) return false;
    User duplicate = findUserByUsername(username);
    if (duplicate != null && duplicate.getUserId() != userId) return false;
    target.updateProfile(username.trim(), email == null ? "" : email.trim());
    return true;
  }

  public boolean changePassword(int userId, String newPassword) {
    User target = findUserById(userId);
    if (target == null || newPassword == null || newPassword.length() < 8) return false;
    boolean isSelf = currentUser != null && currentUser.getUserId() == userId;
    if (!isSelf && !canPerform(UserAction.UPDATE_USER)) return false;
    target.changePassword(newPassword);
    return true;
  }

  public boolean deleteUser(int userId) {
    User target = findUserById(userId);
    if (target == null || !canPerform(UserAction.DELETE_USER)
        || target.getRole() == UserRole.ADMIN) return false;
    users.remove(target);
    if (currentUser == target) currentUser = null;
    return true;
  }
}
