package com.auction.storage;

import com.auction.common.model.Auction;
import com.auction.common.model.Bidder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageContextTest {
    @TempDir
    Path tempDir;

    @Test
    void allRepositoriesPersistAcrossContexts() {
        StorageContext first = new StorageContext(tempDir);
        Bidder bidder = new Bidder("an", "hash", "an@mail.com");
        Auction auction = new Auction("item-1", "seller-1", new BigDecimal("100"), new BigDecimal("10"),
                Instant.parse("2026-12-04T10:00:00Z"), Instant.parse("2026-12-04T11:00:00Z"));
        first.users().save(bidder);
        first.auctions().save(auction);

        StorageContext second = new StorageContext(tempDir);

        assertTrue(second.users().existsByUsername("an"));
        assertEquals(auction.getId(), second.auctions().findById(auction.getId()).orElseThrow().getId());
        assertTrue(second.items().findAll().isEmpty());
        assertTrue(second.bids().findByAuctionId(auction.getId()).isEmpty());
    }
}