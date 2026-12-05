package com.auction.storage.repository;

import com.auction.common.enums.ItemType;
import com.auction.common.model.Art;
import com.auction.common.model.Electronics;
import com.auction.common.model.Item;
import com.auction.common.model.Vehicle;
import com.auction.storage.file.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileItemRepositoryTest {
    @TempDir
    Path tempDir;

    private Electronics phone() {
        return new Electronics("seller-1", "Dien thoai", "Con moi", new BigDecimal("5000000"), "Apple", 12);
    }

    @Test
    void itemsSurviveRestartWithCorrectSubclassAndFields() {
        FileItemRepository first = new FileItemRepository(new FileStorageService(tempDir));
        Electronics electronics = phone();
        Art art = new Art("seller-1", "Tranh", "Son dau", new BigDecimal("2000000"), "Hoa si A", 1998);
        Vehicle vehicle = new Vehicle("seller-2", "Xe may", "Cu", new BigDecimal("9000000"), "Honda", 2018, 30000);
        first.save(electronics);
        first.save(art);
        first.save(vehicle);

        FileItemRepository second = new FileItemRepository(new FileStorageService(tempDir));

        assertEquals(3, second.findAll().size());
        Item restored = second.findById(electronics.getId()).orElseThrow();
        assertInstanceOf(Electronics.class, restored);
        assertEquals(ItemType.ELECTRONICS, restored.getType());
        assertEquals(0, new BigDecimal("5000000").compareTo(restored.getStartingPrice()));
        assertEquals(electronics.describe(), restored.describe());
        assertInstanceOf(Vehicle.class, second.findById(vehicle.getId()).orElseThrow());
    }

    @Test
    void findBySellerIdFiltersCorrectly() {
        FileItemRepository repository = new FileItemRepository(new FileStorageService(tempDir));
        repository.save(phone());
        repository.save(new Art("seller-1", "Tranh", "Son dau", new BigDecimal("2000000"), "Hoa si A", 1998));
        repository.save(new Vehicle("seller-2", "Xe may", "Cu", new BigDecimal("9000000"), "Honda", 2018, 30000));

        assertEquals(2, repository.findBySellerId("seller-1").size());
        assertEquals(1, repository.findBySellerId("seller-2").size());
        assertTrue(repository.findBySellerId("seller-3").isEmpty());
    }

    @Test
    void deleteRemovesItemAndPersistsTheDeletion() {
        FileItemRepository first = new FileItemRepository(new FileStorageService(tempDir));
        Electronics electronics = first.save(phone()) instanceof Electronics e ? e : null;
        first.deleteById(electronics.getId());

        FileItemRepository second = new FileItemRepository(new FileStorageService(tempDir));

        assertTrue(second.findById(electronics.getId()).isEmpty());
        assertTrue(second.findAll().isEmpty());
    }

    @Test
    void deletingUnknownIdDoesNothing() {
        FileItemRepository repository = new FileItemRepository(new FileStorageService(tempDir));
        repository.save(phone());

        repository.deleteById("khong-co");

        assertEquals(1, repository.findAll().size());
    }
}