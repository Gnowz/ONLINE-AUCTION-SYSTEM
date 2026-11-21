package com.auction.demo;

import com.auction.common.enums.UserRole;
import com.auction.common.model.User;
import com.auction.server.service.UserManager;
import java.util.Scanner;

public class Main {
  public static void main(String[] args) {
    Scanner scanner = new Scanner(System.in);
    UserManager userManager = new UserManager("admin", "AdminPass123");

    int choice = -1;

    while (choice != 0) {
      System.out.println("\n===== USER MANAGEMENT =====");
      System.out.println("1. Register");
      System.out.println("2. Login");
      System.out.println("3. Logout");
      System.out.println("4. Current user");
      System.out.println("5. Show all users (Admin)");
      System.out.println("0. Exit");
      System.out.print("Choose: ");

      String input = scanner.nextLine();

      try {
        choice = Integer.parseInt(input);
      } catch (NumberFormatException e) {
        System.out.println("Invalid choice.");
        continue;
      }

      switch (choice) {
        case 1:
          System.out.print("Username: ");
          String username = scanner.nextLine();

          System.out.print("Password: ");
          String password = scanner.nextLine();

          System.out.println("1. Bidder");
          System.out.println("2. Seller");
          System.out.print("Choose role: ");
          String roleChoice = scanner.nextLine();

          UserRole role;

          if (roleChoice.equals("1")) {
            role = UserRole.BIDDER;
          } else if (roleChoice.equals("2")) {
            role = UserRole.SELLER;
          } else {
            System.out.println("Invalid role.");
            break;
          }

          if (userManager.registerUser(username, password, role)) {
            System.out.println("Registration successful.");
          } else {
            System.out.println("Registration failed.");
          }
          break;

        case 2:
          System.out.print("Username: ");
          username = scanner.nextLine();

          System.out.print("Password: ");
          password = scanner.nextLine();

          if (userManager.login(username, password)) {
            System.out.println("Login successful.");
          } else {
            System.out.println("Login failed.");
          }
          break;

        case 3:
          if (userManager.getCurrentUser() != null) {
            userManager.logout();
            System.out.println("Logout successful.");
          } else {
            System.out.println("No user is logged in.");
          }
          break;

        case 4:
          User currentUser = userManager.getCurrentUser();

          if (currentUser != null) {
            System.out.println("ID: " + currentUser.getUserId());
            System.out.println("Username: " + currentUser.getUsername());
            currentUser.showRole();
          } else {
            System.out.println("No user is logged in.");
          }
          break;

        case 5:
          currentUser = userManager.getCurrentUser();

          if (currentUser != null && currentUser.getRole() == UserRole.ADMIN) {
            for (User user : userManager.getAllUsers()) {
              System.out.println("ID: " + user.getUserId()
                  + " | Username: " + user.getUsername()
                  + " | Role: " + user.getRole());
            }
          } else {
            System.out.println("Access denied. Admin only.");
          }
          break;

        case 0:
          System.out.println("Program closed.");
          break;

        default:
          System.out.println("Invalid choice.");
      }
    }

    scanner.close();
  }
}
