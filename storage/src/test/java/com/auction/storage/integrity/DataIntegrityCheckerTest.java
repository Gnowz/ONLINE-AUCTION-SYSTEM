package com.auction.storage.integrity;

import com.auction.common.model.Auction;
import com.auction.common.model.Bid;
import com.auction.storage.file.FileStorageService;
import com.auction.storage.repository.FileAuctionRepository;
import com.auction.storage.repository.FileBidRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataIntegrityCheckerTest {
    @TempDir
    Path tempDir;

    private FileAuctionRepository auctions;
    private FileBidRepository bids;
    private DataIntegrityChecker checker;

    @BeforeEach
    void setUp() {
        FileStorageService storage = new FileStorageService(tempDir);
        auctions = new FileAuctionRepository(storage);
        bids = new FileBidRepository(storage);
        checker = new DataIntegrityChecker(auctions, bids);
    }

    private Auction newAuction(String leader, String price) {
        Auction auction = new Auction("item-1", "seller-1", new BigDecimal("100"), new BigDecimal("10"),
                Instant.parse("2026-12-04T10:00:00Z"), Instant.parse("2026-12-04T11:00:00Z"));
        auction.setLeadingBidderId(leader);
        auction.setCurrentPrice(new BigDecimal(price));
        return auctions.save(auction);
    }

    @Test
    void consistentDataHasNoProblems() {
        Auction auction = newAuction("bidder-1", "120");
        bids.save(new Bid(auction.getId(), "bidder-2", new BigDecimal("100")));
        bids.save(new Bid(auction.getId(), "bidder-1", new BigDecimal("120")));

        assertTrue(checker.check().isEmpty());
    }

    @Test
    void auctionWithoutBidsAndWithoutLeaderIsFine() {
        newAuction(null, "100");

        assertTrue(checker.check().isEmpty());
    }

    @Test
    void detectsLeaderWithoutBidHistory() {
        newAuction("bidder-1", "120");

        List<String> problems = checker.check();

        assertEquals(1, problems.size());
    }

    @Test
    void detectsBidsWithoutLeader() {
        Auction auction = newAuction(null, "100");
        bids.save(new Bid(auction.getId(), "bidder-1", new BigDecimal("100")));

        assertEquals(1, checker.check().size());
    }

    @Test
    void detectsPriceMismatchWithLastBid() {
        Auction auction = newAuction("bidder-1", "150");
        bids.save(new Bid(auction.getId(), "bidder-1", new BigDecimal("120")));

        List<String> problems = checker.check();

        assertEquals(1, problems.size());
    }

    @Test
    void detectsNonIncreasingHistory() {
        Auction auction = newAuction("bidder-1", "100");
        bids.save(new Bid(auction.getId(), "bidder-2", new BigDecimal("120")));
        bids.save(new Bid(auction.getId(), "bidder-1", new BigDecimal("100")));

        assertEquals(1, checker.check().size());
    }
}