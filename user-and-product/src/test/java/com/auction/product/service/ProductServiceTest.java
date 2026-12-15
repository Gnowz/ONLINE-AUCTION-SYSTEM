package com.auction.product.service;

import com.auction.auction.repository.AuctionRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.enums.UserRole;
import com.auction.common.exception.PermissionDeniedException;
import com.auction.common.exception.ValidationException;
import com.auction.common.model.Auction;
import com.auction.common.model.Electronics;
import com.auction.common.model.Item;
import com.auction.common.model.Seller;
import com.auction.common.model.User;
import com.auction.product.repository.ItemRepository;
import com.auction.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductServiceTest {
    private final InMemoryItemRepository items = new InMemoryItemRepository();
    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final InMemoryAuctionRepository auctions = new InMemoryAuctionRepository();
    private ProductService service;
    private Seller seller;
    private Seller otherSeller;

    @BeforeEach
    void setUp() {
        service = new ProductService(items, users, auctions);
        seller = new Seller("seller", "hash", "seller@example.com", "Seller Shop");
        otherSeller = new Seller("other", "hash", "other@example.com", "Other Shop");
        users.save(seller);
        users.save(otherSeller);
    }

    @Test
    void sellerCanCreateListUpdateAndDeleteOwnProduct() {
        Item item = service.createProduct(seller.getId(),
                new Electronics(seller.getId(), "Laptop", "Used laptop",
                        new BigDecimal("100.00"), "Example", 12));

        assertEquals(1, service.getAllProducts().size());
        assertEquals(item, service.getProductById(item.getId()));

        Item updated = service.updateProduct(seller.getId(), item.getId(),
                "Updated laptop", "Good condition", new BigDecimal("125.00"));
        assertEquals("Updated laptop", updated.getName());
        assertEquals(new BigDecimal("125.00"), updated.getStartingPrice());

        service.deleteProduct(seller.getId(), item.getId());
        assertEquals(0, service.getAllProducts().size());
    }

    @Test
    void productActionsRequireTheOwningSellerAndValidDetails() {
        Item item = service.createProduct(seller.getId(),
                new Electronics(seller.getId(), "Laptop", "Used laptop",
                        new BigDecimal("100.00"), "Example", 12));

        assertThrows(PermissionDeniedException.class, () -> service.updateProduct(
                otherSeller.getId(), item.getId(), "Changed", "Description",
                new BigDecimal("110.00")));
        assertThrows(PermissionDeniedException.class,
                () -> service.deleteProduct(otherSeller.getId(), item.getId()));
        assertThrows(ValidationException.class, () -> service.updateProduct(
                seller.getId(), item.getId(), " ", "Description", new BigDecimal("1.00")));
        assertEquals(1, service.getProductsBySeller(seller.getId()).size());
    }

    @Test
    void productsLinkedToAuctionsCannotBeChangedOrDeleted() {
        Item item = service.createProduct(seller.getId(),
                new Electronics(seller.getId(), "Laptop", "Used laptop",
                        new BigDecimal("100.00"), "Example", 12));
        auctions.save(new Auction(item.getId(), seller.getId(), item.getStartingPrice(),
                BigDecimal.ZERO, Instant.now(), Instant.now().plusSeconds(60)));

        assertThrows(ValidationException.class, () -> service.updateProduct(
                seller.getId(), item.getId(), "Changed", "Description",
                new BigDecimal("110.00")));
        assertThrows(ValidationException.class,
                () -> service.deleteProduct(seller.getId(), item.getId()));
        assertEquals(1, service.getAllProducts().size());
    }

    @Test
    void biddersCannotCreateProducts() {
        User bidder = new com.auction.common.model.Bidder(
                "bidder", "hash", "bidder@example.com");
        users.save(bidder);
        Item item = new Electronics(bidder.getId(), "Laptop", "Used laptop",
                new BigDecimal("100.00"), "Example", 12);

        assertThrows(PermissionDeniedException.class,
                () -> service.createProduct(bidder.getId(), item));
    }

    private static final class InMemoryItemRepository implements ItemRepository {
        private final Map<String, Item> items = new HashMap<>();

        @Override
        public Item save(Item item) {
            items.put(item.getId(), item);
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
                    .toList();
        }

        @Override
        public void deleteById(String id) {
            items.remove(id);
        }
    }

    private static final class InMemoryUserRepository implements UserRepository {
        private final Map<String, User> users = new HashMap<>();

        @Override
        public User save(User user) {
            users.put(user.getId(), user);
            return user;
        }

        @Override
        public Optional<User> findById(String id) {
            return Optional.ofNullable(users.get(id));
        }

        @Override
        public Optional<User> findByUsername(String username) {
            return users.values().stream()
                    .filter(user -> user.getUsername().equals(username))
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
    }

    private static final class InMemoryAuctionRepository implements AuctionRepository {
        private final Map<String, Auction> auctions = new HashMap<>();

        @Override
        public Auction save(Auction auction) {
            auctions.put(auction.getId(), auction);
            return auction;
        }

        @Override
        public Optional<Auction> findById(String id) {
            return Optional.ofNullable(auctions.get(id));
        }

        @Override
        public List<Auction> findAll() {
            return new ArrayList<>(auctions.values());
        }

        @Override
        public List<Auction> findByStatus(AuctionStatus status) {
            return auctions.values().stream()
                    .filter(auction -> auction.getStatus() == status)
                    .toList();
        }
    }
}
