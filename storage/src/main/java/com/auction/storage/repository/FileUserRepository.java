package com.auction.storage.repository;

import com.auction.common.model.User;
import com.auction.storage.file.FileStorageService;
import com.auction.user.repository.UserRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class FileUserRepository implements UserRepository {
    private static final String FILE_NAME = "users.dat";
    private final FileStorageService storage;
    private final Map<String, User> users = new ConcurrentHashMap<>();

    public FileUserRepository(FileStorageService storage) {
        this.storage = Objects.requireNonNull(storage);
        storage.<HashMap<String, User>>load(FILE_NAME).ifPresent(users::putAll);
    }

    @Override
    public synchronized User save(User user) {
        User previous = users.put(user.getId(), user);
        try {
            storage.save(FILE_NAME, new HashMap<>(users));
            return user;
        } catch (RuntimeException failure) {
            if (previous == null) {
                users.remove(user.getId());
            } else {
                users.put(user.getId(), previous);
            }
            throw failure;
        }
    }

    @Override
    public Optional<User> findById(String id) {
        return Optional.ofNullable(users.get(id));
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return users.values().stream()
                .filter(u -> u.getUsername().equalsIgnoreCase(username))
                .findFirst();
    }

    @Override
    public boolean existsByUsername(String username) {
        return findByUsername(username).isPresent();
    }

    @Override
    public List<User> findAll() {
        return new ArrayList<>(users.values());
    }

    @Override
    public synchronized void deleteById(String id) {
        User removed = users.remove(id);
        if (removed != null) {
            try {
                storage.save(FILE_NAME, new HashMap<>(users));
            } catch (RuntimeException failure) {
                users.put(id, removed);
                throw failure;
            }
        }
    }
}
