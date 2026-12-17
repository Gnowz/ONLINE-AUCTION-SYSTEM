package com.auction.user.service;

import com.auction.user.enums.UserAction;
import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.User;
import com.auction.user.factory.AdminFactory;
import com.auction.user.factory.BidderFactory;
import com.auction.user.factory.SellerFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * In-memory user service based on the selected feature user-module behavior.
 * Authentication is stateless: the server keeps identity per connection in SessionManager,
 * never as a process-wide currentUser field here.
 */
public final class UserManager {
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 1024;

    private final PasswordHasher passwordHasher;
    private final Map<String, User> usersById = new LinkedHashMap<>();
    private final Map<String, User> usersByUsername = new LinkedHashMap<>();

    public UserManager() { this(new PasswordHasher()); }

    UserManager(PasswordHasher passwordHasher) {
        if (passwordHasher == null) throw new IllegalArgumentException("Password hasher must not be null.");
        this.passwordHasher = passwordHasher;
    }

    /** Adds a trusted pre-provisioned administrator with a previously encoded password. */
    public UserManager(Admin initialAdmin) {
        this();
        if (initialAdmin == null || !isValidUsername(initialAdmin.getUsername())
                || !isValidEmail(initialAdmin.getEmail())
                || !passwordHasher.isValidEncodedHash(initialAdmin.getPasswordHash())) {
            throw new IllegalArgumentException("A valid administrator with a hashed password is required.");
        }
        addUser(initialAdmin);
    }

    public synchronized boolean registerUser(String username, String password, String email, UserRole role) {
        return registerUser(username, password, email, role, null);
    }

    public synchronized boolean registerUser(
            String username, String password, String email, UserRole role, String shopName) {
        if (!isValidUsername(username) || !isValidPassword(password) || !isValidEmail(email)
                || role == null || role == UserRole.ADMIN
                || (role == UserRole.SELLER && !isValidShopName(shopName))
                || (role == UserRole.BIDDER && shopName != null)) return false;

        String key = normalizeUsername(username);
        if (usersByUsername.containsKey(key)) return false;
        String encodedHash = passwordHasher.hashPassword(password);
        User user = role == UserRole.BIDDER
                ? new BidderFactory().createUser(username.trim(), encodedHash, email.trim(), null)
                : new SellerFactory().createUser(username.trim(), encodedHash, email.trim(), shopName.trim());
        addUser(user);
        return true;
    }

    public synchronized boolean registerBidder(String username, String password, String email) {
        return registerUser(username, password, email, UserRole.BIDDER);
    }

    public synchronized boolean registerSeller(String username, String password, String email, String shopName) {
        return registerUser(username, password, email, UserRole.SELLER, shopName);
    }

    /** Returns the authenticated user, or null when credentials are invalid. */
    public synchronized User authenticate(String username, String password) {
        if (username == null || password == null) return null;
        User user = usersByUsername.get(normalizeUsername(username));
        return user != null && passwordHasher.verifyPassword(password, user.getPasswordHash()) ? user : null;
    }

    public synchronized User findUserByUsername(String username) {
        if (username == null) return null;
        return usersByUsername.get(normalizeUsername(username));
    }

    public synchronized User findUserById(String userId) {
        return userId == null ? null : usersById.get(userId);
    }

    public synchronized boolean canPerform(String actorId, UserAction action) {
        User actor = findUserById(actorId);
        if (actor == null || action == null) return false;
        if (actor.getRole() == UserRole.ADMIN) return true;
        return actor.getRole() == UserRole.SELLER && action == UserAction.MANAGE_PRODUCTS;
    }

    public synchronized List<User> getAllUsers(String actorId) {
        requireAdministrator(actorId);
        return Collections.unmodifiableList(new ArrayList<>(usersById.values()));
    }

    public synchronized boolean updateUserProfile(
            String actorId, String targetId, String username, String email) {
        User actor = findUserById(actorId);
        User target = findUserById(targetId);
        if (actor == null || target == null || !isValidUsername(username) || !isValidEmail(email)) return false;
        if (!actorId.equals(targetId) && actor.getRole() != UserRole.ADMIN) return false;
        User duplicate = usersByUsername.get(normalizeUsername(username));
        if (duplicate != null && !duplicate.getId().equals(targetId)) return false;
        usersByUsername.remove(normalizeUsername(target.getUsername()));
        target.setUsername(username.trim());
        target.setEmail(email.trim());
        usersByUsername.put(normalizeUsername(target.getUsername()), target);
        return true;
    }

    public synchronized boolean changePassword(
            String actorId, String targetId, String currentPassword, String newPassword) {
        User actor = findUserById(actorId);
        User target = findUserById(targetId);
        if (actor == null || target == null || !isValidPassword(newPassword)) return false;
        boolean isSelf = actorId.equals(targetId);
        if (!isSelf && actor.getRole() != UserRole.ADMIN) return false;
        if (isSelf && !passwordHasher.verifyPassword(currentPassword, target.getPasswordHash())) return false;
        target.setPasswordHash(passwordHasher.hashPassword(newPassword));
        return true;
    }

    public synchronized boolean deleteUser(String actorId, String targetId) {
        User actor = findUserById(actorId);
        User target = findUserById(targetId);
        if (actor == null || actor.getRole() != UserRole.ADMIN || target == null
                || target.getRole() == UserRole.ADMIN) return false;
        usersById.remove(targetId);
        usersByUsername.remove(normalizeUsername(target.getUsername()));
        return true;
    }

    /** Keeps the in-memory registration index aligned after a persisted profile update. */
    public synchronized void synchronizeUser(User user) {
        if (user == null) return;
        User previous = usersById.put(user.getId(), user);
        if (previous != null) {
            usersByUsername.remove(normalizeUsername(previous.getUsername()));
        }
        usersByUsername.put(normalizeUsername(user.getUsername()), user);
    }

    /** Removes a deleted account from the in-memory registration index, if present. */
    public synchronized void removeCachedUser(String userId) {
        if (userId == null) return;
        User removed = usersById.remove(userId);
        if (removed != null) {
            usersByUsername.remove(normalizeUsername(removed.getUsername()));
        }
    }

    private void addUser(User user) {
        usersById.put(user.getId(), user);
        usersByUsername.put(normalizeUsername(user.getUsername()), user);
    }

    private void requireAdministrator(String actorId) {
        User actor = findUserById(actorId);
        if (actor == null || actor.getRole() != UserRole.ADMIN)
            throw new SecurityException("Administrator access is required.");
    }

    private static boolean isValidUsername(String value) {
        return value != null && value.trim().matches("[A-Za-z0-9._-]{3,50}");
    }
    private static boolean isValidPassword(String value) {
        return value != null && value.length() >= MIN_PASSWORD_LENGTH && value.length() <= MAX_PASSWORD_LENGTH;
    }
    private static boolean isValidEmail(String value) {
        return value != null && value.length() <= 254 && value.trim().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    }
    private static boolean isValidShopName(String value) {
        return value != null && !value.trim().isEmpty() && value.trim().length() <= 100;
    }
    private static String normalizeUsername(String value) { return value.trim().toLowerCase(Locale.ROOT); }
}
