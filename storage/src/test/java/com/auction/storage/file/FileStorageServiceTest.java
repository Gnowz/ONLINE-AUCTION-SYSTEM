package com.auction.storage.file;

import com.auction.common.enums.AuctionStatus;
import com.auction.common.exception.AuctionException;
import com.auction.common.exception.ErrorCode;
import com.auction.common.model.Auction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileStorageServiceTest {
    @TempDir
    Path tempDir;

    private Auction newAuction() {
        Auction auction = new Auction("item-1", "seller-1", new BigDecimal("100"), new BigDecimal("10"),
                Instant.parse("2026-11-26T10:00:00Z"), Instant.parse("2026-11-26T11:00:00Z"));
        auction.setStatus(AuctionStatus.RUNNING);
        auction.setLeadingBidderId("bidder-1");
        auction.setCurrentPrice(new BigDecimal("120"));
        return auction;
    }

    @Test
    void savesAndLoadsAuctionWithAllFields() {
        FileStorageService storage = new FileStorageService(tempDir);
        Auction auction = newAuction();
        HashMap<String, Auction> data = new HashMap<>();
        data.put(auction.getId(), auction);

        storage.save("auctions.dat", data);
        HashMap<String, Auction> loaded = storage.<HashMap<String, Auction>>load("auctions.dat").orElseThrow();

        Auction restored = loaded.get(auction.getId());
        assertEquals(auction.getId(), restored.getId());
        assertEquals(auction.getItemId(), restored.getItemId());
        assertEquals(auction.getSellerId(), restored.getSellerId());
        assertEquals(AuctionStatus.RUNNING, restored.getStatus());
        assertEquals("bidder-1", restored.getLeadingBidderId());
        assertEquals(0, new BigDecimal("120").compareTo(restored.getCurrentPrice()));
        assertEquals(auction.getStartTime(), restored.getStartTime());
        assertEquals(auction.getEndTime(), restored.getEndTime());
    }

    @Test
    void loadReturnsEmptyWhenFileDoesNotExist() {
        FileStorageService storage = new FileStorageService(tempDir);

        Optional<HashMap<String, Auction>> loaded = storage.load("khong-co.dat");

        assertTrue(loaded.isEmpty());
    }

    @Test
    void loadThrowsClearErrorWhenFileIsCorrupted() throws IOException {
        FileStorageService storage = new FileStorageService(tempDir);
        Files.write(tempDir.resolve("hong.dat"), new byte[]{1, 2, 3, 4, 5});

        AuctionException ex = assertThrows(AuctionException.class, () -> storage.load("hong.dat"));

        assertEquals(ErrorCode.INTERNAL_ERROR, ex.getErrorCode());
    }

    @Test
    void overwriteReplacesOldDataAndLeavesNoTempFile() {
        FileStorageService storage = new FileStorageService(tempDir);
        HashMap<String, String> first = new HashMap<>();
        first.put("k", "cu");
        HashMap<String, String> second = new HashMap<>();
        second.put("k", "moi");

        storage.save("data.dat", first);
        storage.save("data.dat", second);

        HashMap<String, String> loaded = storage.<HashMap<String, String>>load("data.dat").orElseThrow();
        assertEquals("moi", loaded.get("k"));
        assertFalse(Files.exists(tempDir.resolve("data.dat.tmp")));
    }

    @Test
    void createsDirectoryWhenMissing() {
        Path nested = tempDir.resolve("a").resolve("b");
        FileStorageService storage = new FileStorageService(nested);

        storage.save("x.dat", new HashMap<String, String>());

        assertTrue(Files.exists(nested.resolve("x.dat")));
    }
}