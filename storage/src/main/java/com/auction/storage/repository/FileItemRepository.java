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
        items.put(item.getId(), item);
        persist();
        return item;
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
                .filter(item -> item.getSellerId().equals(sellerId))
                .collect(Collectors.toList());
    }

    @Override
    public synchronized void deleteById(String id) {
        if (items.remove(id) != null) {
            persist();
        }
    }

    private void persist() {
        storage.save(FILE_NAME, new HashMap<>(items));
    }
}