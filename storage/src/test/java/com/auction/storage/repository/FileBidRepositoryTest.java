package com.auction.storage.repository;

import com.auction.common.model.Bid;
import com.auction.storage.file.FileStorageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileBidRepositoryTest {
    @TempDir
    Path tempDir;

    @Test
    void bidsSurviveRestartInOrder() {
        FileBidRepository first = new FileBidRepository(new FileStorageService(tempDir));
        first.save(new Bid("auction-1", "bidder-1", new BigDecimal("100")));
        first.save(new Bid("auction-1", "bidder-2", new BigDecimal("120")));
        first.save(new Bid("auction-2", "bidder-1", new BigDecimal("50")));

        FileBidRepository second = new FileBidRepository(new FileStorageService(tempDir));

        List<Bid> history = second.findByAuctionId("auction-1");
        assertEquals(2, history.size());
        assertEquals("bidder-1", history.get(0).getBidderId());
        assertEquals(0, new BigDecimal("120").compareTo(history.get(1).getAmount()));
        assertEquals(1, second.findByAuctionId("auction-2").size());
    }

    @Test
    void unknownAuctionReturnsEmptyList() {
        FileBidRepository repository = new FileBidRepository(new FileStorageService(tempDir));

        assertTrue(repository.findByAuctionId("khong-co").isEmpty());
    }
}