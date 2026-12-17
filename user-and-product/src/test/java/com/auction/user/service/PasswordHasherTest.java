package com.auction.user.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHasherTest {
    private final PasswordHasher passwordHasher = new PasswordHasher();

    @Test
    void verifiesCorrectPassword() {
        String encodedHash = passwordHasher.hashPassword("correct-horse");

        assertTrue(passwordHasher.verifyPassword("correct-horse", encodedHash));
    }

    @Test
    void rejectsIncorrectPassword() {
        String encodedHash = passwordHasher.hashPassword("correct-horse");

        assertFalse(passwordHasher.verifyPassword("wrong-password", encodedHash));
    }

    @Test
    void usesDifferentSaltsForIdenticalPasswords() {
        String firstHash = passwordHasher.hashPassword("same-password");
        String secondHash = passwordHasher.hashPassword("same-password");

        assertNotEquals(firstHash, secondHash);
    }

    @Test
    void handlesNullAndEmptyPasswords() {
        assertThrows(IllegalArgumentException.class, () -> passwordHasher.hashPassword(null));
        assertThrows(IllegalArgumentException.class, () -> passwordHasher.hashPassword(""));
        assertFalse(passwordHasher.verifyPassword(null, "malformed"));
        assertFalse(passwordHasher.verifyPassword("", "malformed"));
    }

    @Test
    void rejectsMalformedHashesSafely() {
        assertFalse(passwordHasher.verifyPassword("password", null));
        assertFalse(passwordHasher.verifyPassword("password", "not-a-hash"));
        assertFalse(passwordHasher.verifyPassword("password",
                "PBKDF2WithHmacSHA256$999999999$YWJj$ZGVm"));
    }
}
