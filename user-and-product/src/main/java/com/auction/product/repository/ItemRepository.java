package com.auction.product.repository;

import com.auction.common.model.Item;

import java.util.List;
import java.util.Optional;

public interface ItemRepository {
    Item save(Item item);

    Optional<Item> findById(String id);

    List<Item> findAll();

    List<Item> findBySellerId(String sellerId);

    void deleteById(String id);
}