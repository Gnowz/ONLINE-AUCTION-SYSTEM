package com.auction.product.service;

import com.auction.auction.repository.AuctionRepository;
import com.auction.common.exception.PermissionDeniedException;
import com.auction.common.exception.ResourceNotFoundException;
import com.auction.common.exception.ValidationException;
import com.auction.common.model.Art;
import com.auction.common.model.Electronics;
import com.auction.common.model.Item;
import com.auction.common.model.Seller;
import com.auction.common.model.User;
import com.auction.common.model.Vehicle;
import com.auction.product.repository.ItemRepository;
import com.auction.user.repository.UserRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public class ProductService {
    private final ItemRepository itemRepository;
    private final UserRepository userRepository;
    private final AuctionRepository auctionRepository;

    public ProductService(ItemRepository itemRepository, UserRepository userRepository,
                          AuctionRepository auctionRepository) {
        this.itemRepository = Objects.requireNonNull(itemRepository);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
    }

    public Item createProduct(String sellerId, Item item) {
        Seller seller = requireSeller(sellerId);
        if (item == null) {
            throw new ValidationException("Product is required.");
        }
        if (!seller.getId().equals(item.getSellerId())) {
            throw new PermissionDeniedException("A product must belong to the seller creating it.");
        }
        validateItem(item);
        return itemRepository.save(item);
    }

    public Item updateProduct(String sellerId, String itemId, String name,
                              String description, BigDecimal startingPrice) {
        return updateProduct(sellerId, itemId, name, description, startingPrice, null);
    }

    public Item updateProduct(String sellerId, String itemId, String name,
                              String description, BigDecimal startingPrice,
                              Consumer<Item> mutator) {
        requireSeller(sellerId);
        Item item = findProduct(itemId);
        requireOwner(sellerId, item);
        requireNotInAuction(item);
        validateFields(name, description, startingPrice);

        item.setName(name.trim());
        item.setDescription(description.trim());
        item.setStartingPrice(startingPrice);
        if (mutator != null) {
            mutator.accept(item);
        }
        validateItem(item);
        return itemRepository.save(item);
    }

    public void deleteProduct(String sellerId, String itemId) {
        requireSeller(sellerId);
        Item item = findProduct(itemId);
        requireOwner(sellerId, item);
        requireNotInAuction(item);
        itemRepository.deleteById(itemId);
    }

    /** Administrator moderation path. The network handler must authenticate ADMIN first. */
    public void deleteProductAsAdministrator(String itemId) {
        Item item = findProduct(itemId);
        requireNotInAuction(item);
        itemRepository.deleteById(itemId);
    }

    public Item getProductById(String itemId) {
        return findProduct(itemId);
    }

    public List<Item> getAllProducts() {
        return List.copyOf(itemRepository.findAll());
    }

    public List<Item> getProductsBySeller(String sellerId) {
        requireSeller(sellerId);
        return List.copyOf(itemRepository.findBySellerId(sellerId));
    }

    private Seller requireSeller(String sellerId) {
        if (sellerId == null || sellerId.isBlank()) {
            throw new ValidationException("Seller id is required.");
        }
        User user = userRepository.findById(sellerId)
                .orElseThrow(() -> new ResourceNotFoundException("Seller was not found."));
        if (!(user instanceof Seller seller)) {
            throw new PermissionDeniedException("Only a seller can manage products.");
        }
        return seller;
    }

    private Item findProduct(String itemId) {
        if (itemId == null || itemId.isBlank()) {
            throw new ValidationException("Product id is required.");
        }
        return itemRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Product was not found."));
    }

    private void requireOwner(String sellerId, Item item) {
        if (!sellerId.equals(item.getSellerId())) {
            throw new PermissionDeniedException("A seller can only manage their own products.");
        }
    }

    private void requireNotInAuction(Item item) {
        boolean listed = auctionRepository.findAll().stream()
                .anyMatch(auction -> item.getId().equals(auction.getItemId()));
        if (listed) {
            throw new ValidationException("A product linked to an auction cannot be changed or deleted.");
        }
    }

    private void validateItem(Item item) {
        validateFields(item.getName(), item.getDescription(), item.getStartingPrice());
        if (item instanceof Electronics electronics
                && (isBlank(electronics.getBrand()) || electronics.getWarrantyMonths() < 0)) {
            throw new ValidationException("Electronics must have a brand and a non-negative warranty.");
        }
        if (item instanceof Art art
                && (isBlank(art.getArtist()) || art.getCreationYear() <= 0)) {
            throw new ValidationException("Art must have an artist and a valid creation year.");
        }
        if (item instanceof Vehicle vehicle
                && (isBlank(vehicle.getBrand()) || vehicle.getManufactureYear() <= 0
                || vehicle.getMileageKm() < 0)) {
            throw new ValidationException("Vehicle details are invalid.");
        }
    }

    private void validateFields(String name, String description, BigDecimal startingPrice) {
        if (isBlank(name)) {
            throw new ValidationException("Product name is required.");
        }
        if (isBlank(description)) {
            throw new ValidationException("Product description is required.");
        }
        if (startingPrice == null || startingPrice.signum() <= 0) {
            throw new ValidationException("Starting price must be greater than zero.");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
