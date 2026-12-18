package com.auction.common.model;

import com.auction.common.enums.UserRole;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

public abstract class User implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String id;
    private String username;
    private final UserRole role;
    private final Instant createdAt;
    private String passwordHash;
    private String email;

    protected User(String username, String passwordHash, String email, UserRole role) {
        this.id = UUID.randomUUID().toString();
        this.username = username;
        this.passwordHash = passwordHash;
        this.email = email;
        this.role = role;
        this.createdAt = Instant.now();
    }

    public abstract String getDisplayRole();

    public String getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public UserRole getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "{id=" + id + ", username=" + username + ", role=" + role + "}";
    }
}