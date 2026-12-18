package com.auction.server.session;

import com.auction.common.enums.UserRole;
import com.auction.common.model.User;

/** Identity attached to one live TCP connection. */
public final class ClientSession {
    private volatile String userId;
    private volatile UserRole role;

    public boolean isAuthenticated() { return userId != null; }
    public String getUserId() { return userId; }
    public UserRole getRole() { return role; }

    public synchronized void authenticate(User user) {
        if (user == null) throw new IllegalArgumentException("User must not be null.");
        userId = user.getId();
        role = user.getRole();
    }

    public synchronized void logout() { userId = null; role = null; }
}
