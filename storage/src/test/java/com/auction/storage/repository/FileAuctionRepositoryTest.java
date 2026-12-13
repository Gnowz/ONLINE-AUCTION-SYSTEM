package com.auction.storage.repository;

import com.auction.common.enums.AuctionStatus;
import com.auction.common.model.Auction;
import com.auction.storage.file.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileAuctionRepositoryTest {
    @TempDir
    Path tempDir;

    private Auction newAuction() {
        return new Auction("item-1", "seller-1", new BigDecimal("100"), new BigDecimal("10"),
                Instant.parse("2026-12-04T10:00:00Z"), Instant.parse("2026-12-04T11:00:00Z"));
    }

    @Test
    void dataSurvivesRestart() {
        FileAuctionRepository first = new FileAuctionRepository(new FileStorageService(tempDir));
        Auction auction = newAuction();
        auction.setStatus(AuctionStatus.RUNNING);
        first.save(auction);

        FileAuctionRepository second = new FileAuctionRepository(new FileStorageService(tempDir));

        Auction restored = second.findById(auction.getId()).orElseThrow();
        assertEquals(AuctionStatus.RUNNING, restored.getStatus());
        assertEquals(0, new BigDecimal("100").compareTo(restored.getCurrentPrice()));
        assertEquals(1, second.findAll().size());
    }

    @Test
    void updatedStateIsPersisted() {
        FileAuctionRepository first = new FileAuctionRepository(new FileStorageService(tempDir));
        Auction auction = first.save(newAuction());
        auction.setCurrentPrice(new BigDecimal("150"));
        auction.setLeadingBidderId("bidder-1");
        first.save(auction);

        FileAuctionRepository second = new FileAuctionRepository(new FileStorageService(tempDir));

        Auction restored = second.findById(auction.getId()).orElseThrow();
        assertEquals(0, new BigDecimal("150").compareTo(restored.getCurrentPrice()));
        assertEquals("bidder-1", restored.getLeadingBidderId());
    }

    @Test
    void findByStatusFiltersCorrectly() {
        FileAuctionRepository repository = new FileAuctionRepository(new FileStorageService(tempDir));
        Auction running = newAuction();
        running.setStatus(AuctionStatus.RUNNING);
        Auction open = newAuction();
        repository.save(running);
        repository.save(open);

        assertEquals(1, repository.findByStatus(AuctionStatus.RUNNING).size());
        assertEquals(1, repository.findByStatus(AuctionStatus.OPEN).size());
        assertTrue(repository.findByStatus(AuctionStatus.FINISHED).isEmpty());
    }

    @Test
    void unknownIdReturnsEmpty() {
        FileAuctionRepository repository = new FileAuctionRepository(new FileStorageService(tempDir));

        assertTrue(repository.findById("khong-co").isEmpty());
    }
}