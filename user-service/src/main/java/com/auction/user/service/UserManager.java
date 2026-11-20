package com.auction.user.service;

import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.Bidder;
import com.auction.common.model.Seller;
import com.auction.common.model.User;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages users in memory; registered users are not persisted across application restarts.
 */
public class UserManager {
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 1024;

    private final PasswordHasher passwordHasher;
    private final Map<String, User> usersById = new LinkedHashMap<>();
    private final Map<String, User> usersByUsername = new LinkedHashMap<>();
    private User currentUser;

    public UserManager() {
        this(new PasswordHasher());
    }

    UserManager(PasswordHasher passwordHasher) {
        if (passwordHasher == null) {
            throw new IllegalArgumentException("Password hasher must not be null.");
        }
        this.passwordHasher = passwordHasher;
    }

    /**
     * Creates a manager with a trusted, pre-provisioned administrator.
     * The administrator's passwordHash must have been created by PasswordHasher.
     */
    public UserManager(Admin initialAdmin) {
        this();
        if (initialAdmin == null
                || !isValidUsername(initialAdmin.getUsername())
                || !isValidEmail(initialAdmin.getEmail())
                || !passwordHasher.isValidEncodedHash(initialAdmin.getPasswordHash())) {
            throw new IllegalArgumentException("A valid administrator with a hashed password is required.");
        }
        addUser(initialAdmin);
    }

    public synchronized boolean registerUser(
            String username, String password, String email, UserRole role) {
        return registerUser(username, password, email, role, null);
    }

    /**
     * Registers a bidder or seller. A shop name is required for sellers and forbidden for bidders.
     */
    public synchronized boolean registerUser(
            String username, String password, String email, UserRole role, String shopName) {
        if (!isValidUsername(username)
                || !isValidPassword(password)
                || !isValidEmail(email)
                || role == null
                || role == UserRole.ADMIN
                || (role == UserRole.SELLER && !isValidShopName(shopName))
                || (role == UserRole.BIDDER && shopName != null)) {
            return false;
        }

        String normalizedUsername = normalizeUsername(username);
        if (usersByUsername.containsKey(normalizedUsername)) {
            return false;
        }

        String passwordHash = passwordHasher.hashPassword(password);
        User user;
        if (role == UserRole.BIDDER) {
            user = new Bidder(username.trim(), passwordHash, email.trim());
        } else {
            user = new Seller(username.trim(), passwordHash, email.trim(), shopName.trim());
        }
        addUser(user);
        return true;
    }

    public synchronized boolean registerBidder(String username, String password, String email) {
        return registerUser(username, password, email, UserRole.BIDDER);
    }

    public synchronized boolean registerSeller(
            String username, String password, String email, String shopName) {
        return registerUser(username, password, email, UserRole.SELLER, shopName);
    }

    public synchronized boolean login(String username, String password) {
        if (currentUser != null || username == null || password == null) {
            return false;
        }

        User user = usersByUsername.get(normalizeUsername(username));
        if (user != null && passwordHasher.verifyPassword(password, user.getPasswordHash())) {
            currentUser = user;
            return true;
        }
        return false;
    }

    public synchronized void logout() {
        currentUser = null;
    }

    public synchronized User findUserByUsername(String username) {
        if (username == null) {
            return null;
        }
        return usersByUsername.get(normalizeUsername(username));
    }

    public synchronized User findUserById(String userId) {
        if (userId == null) {
            return null;
        }
        return usersById.get(userId);
    }

    public synchronized User getCurrentUser() {
        return currentUser;
    }

    /**
     * Returns an immutable snapshot of the user collection to administrators only.
     */
    public synchronized List<User> getAllUsers() {
        requireAdministrator();
        return List.copyOf(new ArrayList<>(usersById.values()));
    }

    public synchronized void showAllUsers() {
        for (User user : getAllUsers()) {
            System.out.println("ID: " + user.getId()
                    + " | Username: " + user.getUsername()
                    + " | Role: " + user.getRole());
        }
    }

    private void addUser(User user) {
        usersById.put(user.getId(), user);
        usersByUsername.put(normalizeUsername(user.getUsername()), user);
    }

    private void requireAdministrator() {
        if (!(currentUser instanceof Admin)) {
            throw new SecurityException("Administrator access is required.");
        }
    }

    private static boolean isValidUsername(String username) {
        return username != null && username.trim().matches("[A-Za-z0-9._-]{3,50}");
    }

    private static boolean isValidPassword(String password) {
        return password != null
                && password.length() >= MIN_PASSWORD_LENGTH
                && password.length() <= MAX_PASSWORD_LENGTH;
    }

    private static boolean isValidEmail(String email) {
        if (email == null || email.length() > 254) {
            return false;
        }
        return email.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    }

    private static boolean isValidShopName(String shopName) {
        return shopName != null && !shopName.trim().isEmpty() && shopName.trim().length() <= 100;
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
