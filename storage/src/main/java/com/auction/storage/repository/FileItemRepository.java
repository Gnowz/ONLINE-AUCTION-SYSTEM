package com.auction.storage.repository;

import com.auction.common.model.Item;
import com.auction.product.repository.ItemRepository;
import com.auction.storage.file.FileStorageService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class FileItemRepository implements ItemRepository {
    private static final String FILE_NAME = "items.dat";
    private final FileStorageService storage;
    private final Map<String, Item> items = new ConcurrentHashMap<>();

    public FileItemRepository(FileStorageService storage) {
        this.storage = Objects.requireNonNull(storage);
        storage.<HashMap<String, Item>>load(FILE_NAME).ifPresent(items::putAll);
    }

    @Override
    public synchronized Item save(Item item) {
        Item previous = items.put(item.getId(), item);
        try {
            persist();
            return item;
        } catch (RuntimeException failure) {
            if (previous == null) {
                items.remove(item.getId());
            } else {
                items.put(item.getId(), previous);
            }
            throw failure;
        }
    }

    @Override
    public Optional<Item> findById(String id) {
        return Optional.ofNullable(items.get(id));
    }

    @Override
    public List<Item> findAll() {
        return new ArrayList<>(items.values());
    }

    @Override
    public List<Item> findBySellerId(String sellerId) {
        return items.values().stream()
                .filter(i -> i.getSellerId().equals(sellerId))
                .collect(Collectors.toList());
    }

    @Override
    public synchronized void deleteById(String id) {
        Item removed = items.remove(id);
        if (removed != null) {
            try {
                persist();
            } catch (RuntimeException failure) {
                items.put(id, removed);
                throw failure;
            }
        }
    }

    private void persist() {
        storage.save(FILE_NAME, new HashMap<>(items));
    }
}
