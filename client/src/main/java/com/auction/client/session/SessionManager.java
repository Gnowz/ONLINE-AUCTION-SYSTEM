package com.auction.client.session;

import com.google.gson.JsonObject;

/** Holds the identity returned by the server for this TCP session. */
public final class SessionManager {
    private String userId;
    private String username;
    private String role;
    private String email;
    private String shopName;
    private JsonObject accountData = new JsonObject();

    public synchronized void startSession(JsonObject userData) {
        if (userData == null) {
            throw new IllegalArgumentException("User data is required.");
        }
        userId = stringValue(userData, "userId");
        username = stringValue(userData, "username");
        role = stringValue(userData, "role");
        email = stringValue(userData, "email");
        shopName = stringValue(userData, "shopName");
        accountData = userData.deepCopy();
    }

    public synchronized void clear() {
        userId = null;
        username = null;
        role = null;
        email = null;
        shopName = null;
        accountData = new JsonObject();
    }

    public synchronized boolean isAuthenticated() {
        return userId != null && !userId.isBlank();
    }

    public synchronized String getUserId() { return userId; }
    public synchronized String getUsername() { return username; }
    public synchronized String getRole() { return role; }
    public synchronized String getEmail() { return email; }
    public synchronized String getShopName() { return shopName; }
    public synchronized JsonObject getAccountData() { return accountData.deepCopy(); }

    private static String stringValue(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull()
                ? object.get(key).getAsString() : "";
    }
}
