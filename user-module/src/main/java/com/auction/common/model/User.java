package com.auction.common.model;

import com.auction.common.enums.UserRole;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public abstract class User {
  private static final int HASH_ITERATIONS = 120000;
  private static final int HASH_BITS = 256;
  private static final SecureRandom RANDOM = new SecureRandom();

  private final int userId;
  private String username;
  private String email;
  private final String passwordSalt;
  private String passwordHash;
  private final UserRole role;

  protected User(int userId, String username, String password, UserRole role) {
    this.userId = userId;
    this.username = username;
    this.email = "";
    this.passwordSalt = createSalt();
    this.passwordHash = hashPassword(password, passwordSalt);
    this.role = role;
  }

  public int getUserId() { return userId; }
  public String getUsername() { return username; }
  public String getEmail() { return email; }
  public UserRole getRole() { return role; }

  public void updateProfile(String username, String email) {
    this.username = username;
    this.email = email;
  }

  public boolean checkPassword(String password) {
    return password != null && passwordHash.equals(hashPassword(password, passwordSalt));
  }

  public void changePassword(String password) {
    passwordHash = hashPassword(password, passwordSalt);
  }

  private static String createSalt() {
    byte[] bytes = new byte[16];
    RANDOM.nextBytes(bytes);
    return Base64.getEncoder().encodeToString(bytes);
  }

  private static String hashPassword(String password, String salt) {
    PBEKeySpec specification = new PBEKeySpec(password.toCharArray(),
        Base64.getDecoder().decode(salt), HASH_ITERATIONS, HASH_BITS);
    try {
      byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
          .generateSecret(specification).getEncoded();
      return Base64.getEncoder().encodeToString(hash);
    } catch (Exception exception) {
      throw new IllegalStateException("Unable to hash password.", exception);
    } finally {
      specification.clearPassword();
    }
  }

  public abstract void showRole();
}
