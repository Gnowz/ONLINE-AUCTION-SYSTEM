package com.auction.storage.repository;

import com.auction.common.enums.UserRole;
import com.auction.common.model.Admin;
import com.auction.common.model.Bidder;
import com.auction.common.model.Seller;
import com.auction.common.model.User;
import com.auction.storage.file.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileUserRepositoryTest {
    @TempDir
    Path tempDir;

    @Test
    void usersSurviveRestartWithCorrectSubclass() {
        FileUserRepository first = new FileUserRepository(new FileStorageService(tempDir));
        Bidder bidder = new Bidder("an", "hash1", "an@mail.com");
        Seller seller = new Seller("binh", "hash2", "binh@mail.com", "Cua hang Binh");
        Admin admin = new Admin("admin", "hash3", "admin@mail.com");
        first.save(bidder);
        first.save(seller);
        first.save(admin);

        FileUserRepository second = new FileUserRepository(new FileStorageService(tempDir));

        assertEquals(3, second.findAll().size());
        User restoredSeller = second.findById(seller.getId()).orElseThrow();
        assertInstanceOf(Seller.class, restoredSeller);
        assertEquals("Cua hang Binh", ((Seller) restoredSeller).getShopName());
        assertEquals(UserRole.ADMIN, second.findByUsername("admin").orElseThrow().getRole());
        assertEquals("hash1", second.findByUsername("an").orElseThrow().getPasswordHash());
    }

    @Test
    void existsByUsernameWorks() {
        FileUserRepository repository = new FileUserRepository(new FileStorageService(tempDir));
        repository.save(new Bidder("an", "hash", "an@mail.com"));

        assertTrue(repository.existsByUsername("an"));
        assertFalse(repository.existsByUsername("khong-co"));
    }

    @Test
    void unknownLookupsReturnEmpty() {
        FileUserRepository repository = new FileUserRepository(new FileStorageService(tempDir));

        assertTrue(repository.findById("khong-co").isEmpty());
        assertTrue(repository.findByUsername("khong-co").isEmpty());
    }

    @Test
    void updatedUserIsPersisted() {
        FileUserRepository first = new FileUserRepository(new FileStorageService(tempDir));
        Bidder bidder = new Bidder("an", "hash", "an@mail.com");
        first.save(bidder);
        bidder.setEmail("moi@mail.com");
        first.save(bidder);

        FileUserRepository second = new FileUserRepository(new FileStorageService(tempDir));

        assertEquals("moi@mail.com", second.findById(bidder.getId()).orElseThrow().getEmail());
    }
}