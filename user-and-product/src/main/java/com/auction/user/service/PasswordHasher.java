package com.auction.user.service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

public final class PasswordHasher {
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 210_000;
    private static final int MAX_ITERATIONS = 1_000_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final int KEY_BYTES = KEY_BITS / 8;
    private static final int MAX_PASSWORD_LENGTH = 1024;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public String hashPassword(String password) {
        if (password == null || password.isEmpty() || password.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must contain between 1 and 1024 characters.");
        }

        byte[] salt = new byte[SALT_BYTES];
        SECURE_RANDOM.nextBytes(salt);
        byte[] hash = deriveKey(password, salt, ITERATIONS);
        return ALGORITHM + "$" + ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    public boolean verifyPassword(String password, String encodedHash) {
        if (password == null || password.isEmpty() || password.length() > MAX_PASSWORD_LENGTH) {
            return false;
        }

        ParsedHash parsed = parseHash(encodedHash);
        if (parsed == null) {
            return false;
        }

        byte[] candidate = deriveKey(password, parsed.salt, parsed.iterations);
        return MessageDigest.isEqual(parsed.hash, candidate);
    }

    boolean isValidEncodedHash(String encodedHash) {
        return parseHash(encodedHash) != null;
    }

    private byte[] deriveKey(String password, byte[] salt, int iterations) {
        PBEKeySpec keySpec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(keySpec).getEncoded();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to hash password with " + ALGORITHM + ".", exception);
        } finally {
            keySpec.clearPassword();
        }
    }

    private ParsedHash parseHash(String encodedHash) {
        if (encodedHash == null || encodedHash.length() > 128) {
            return null;
        }

        String[] parts = encodedHash.split("\\$", -1);
        if (parts.length != 4 || !ALGORITHM.equals(parts[0])
                || parts[1].length() < 6 || parts[1].length() > 7) {
            return null;
        }

        final int iterations;
        final byte[] salt;
        final byte[] hash;
        try {
            iterations = Integer.parseInt(parts[1]);
            salt = Base64.getDecoder().decode(parts[2]);
            hash = Base64.getDecoder().decode(parts[3]);
        } catch (IllegalArgumentException exception) {
            return null;
        }

        if (iterations < ITERATIONS || iterations > MAX_ITERATIONS
                || salt.length != SALT_BYTES || hash.length != KEY_BYTES) {
            return null;
        }
        return new ParsedHash(iterations, salt, hash);
    }

    private static final class ParsedHash {
        private final int iterations;
        private final byte[] salt;
        private final byte[] hash;

        private ParsedHash(int iterations, byte[] salt, byte[] hash) {
            this.iterations = iterations;
            this.salt = salt;
            this.hash = hash;
        }
    }
}
