package com.auction.user.repository;

import com.auction.common.model.User;

import java.util.List;
import java.util.Optional;

public interface UserRepository {
    User save(User user);
    Optional<User> findById(String id);
    Optional<User> findByUsername(String username);
    boolean existsByUsername(String username);
    List<User> findAll();

    /** Removes a user by id. Implementations should persist this change. */
    default void deleteById(String id) {
        throw new UnsupportedOperationException("User deletion is not supported by this repository.");
    }
}
