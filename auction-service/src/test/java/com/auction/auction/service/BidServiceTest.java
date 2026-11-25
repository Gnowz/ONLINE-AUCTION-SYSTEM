package com.auction.auction.service;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.support.InMemoryAuctionRepository;
import com.auction.auction.support.InMemoryBidRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.exception.PermissionDeniedException;
import com.auction.common.exception.ResourceNotFoundException;
import com.auction.common.exception.ValidationException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionUpdate;
import com.auction.common.model.Bid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BidServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");

    private InMemoryAuctionRepository auctionRepository;
    private InMemoryBidRepository bidRepository;
    private AuctionEventPublisher publisher;
    private List<AuctionUpdate> events;
    private BidService bidService;
    private Auction auction;

    @BeforeEach
    void setUp() {
        auctionRepository = new InMemoryAuctionRepository();
        bidRepository = new InMemoryBidRepository();
        publisher = new AuctionEventPublisher();
        events = new CopyOnWriteArrayList<>();
        publisher.addListener(events::add);
        bidService = new BidService(auctionRepository, bidRepository, new AuctionLockManager(),
                publisher, Clock.fixed(NOW, ZoneOffset.UTC));
        auction = newAuction(AuctionStatus.RUNNING, NOW.minusSeconds(3600), NOW.plusSeconds(3600),
                new BigDecimal("10"));
    }

    private Auction newAuction(AuctionStatus status, Instant start, Instant end, BigDecimal step) {
        Auction created = new Auction("item-1", "seller-1", new BigDecimal("100"), step, start, end);
        created.setStatus(status);
        auctionRepository.save(created);
        return created;
    }

    private BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    @Test
    void acceptsFirstBidAtStartingPrice() {
        Bid bid = bidService.placeBid(auction.getId(), "bidder-1", money("100"));

        assertEquals(auction.getId(), bid.getAuctionId());
        assertEquals(0, money("100").compareTo(auction.getCurrentPrice()));
        assertEquals("bidder-1", auction.getLeadingBidderId());
        assertEquals(1, bidRepository.findByAuctionId(auction.getId()).size());
        assertEquals(1, events.size());
        assertEquals(auction.getId(), events.get(0).getAuctionId());
    }

    @Test
    void acceptsHigherBidThatMeetsMinimumStep() {
        bidService.placeBid(auction.getId(), "bidder-1", money("100"));
        bidService.placeBid(auction.getId(), "bidder-2", money("110"));

        assertEquals(0, money("110").compareTo(auction.getCurrentPrice()));
        assertEquals("bidder-2", auction.getLeadingBidderId());
        assertEquals(2, bidService.getBidHistory(auction.getId()).size());
        assertEquals(2, events.size());
    }

    @Test
    void rejectsFirstBidBelowStartingPriceAndKeepsStateUnchanged() {
        assertThrows(InvalidBidException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-1", money("99")));

        assertEquals(0, money("100").compareTo(auction.getCurrentPrice()));
        assertNull(auction.getLeadingBidderId());
        assertTrue(bidRepository.findByAuctionId(auction.getId()).isEmpty());
        assertTrue(events.isEmpty());
    }

    @Test
    void rejectsBidEqualToCurrentPrice() {
        bidService.placeBid(auction.getId(), "bidder-1", money("100"));

        assertThrows(InvalidBidException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-2", money("100")));

        assertEquals("bidder-1", auction.getLeadingBidderId());
        assertEquals(1, bidRepository.findByAuctionId(auction.getId()).size());
        assertEquals(1, events.size());
    }

    @Test
    void rejectsBidBelowMinimumStep() {
        bidService.placeBid(auction.getId(), "bidder-1", money("100"));

        assertThrows(InvalidBidException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-2", money("105")));

        assertEquals(0, money("100").compareTo(auction.getCurrentPrice()));
        assertEquals("bidder-1", auction.getLeadingBidderId());
    }

    @Test
    void rejectsWhenStatusIsNotRunning() {
        for (AuctionStatus status : List.of(AuctionStatus.OPEN, AuctionStatus.FINISHED,
                AuctionStatus.PAID, AuctionStatus.CANCELED)) {
            Auction closed = newAuction(status, NOW.minusSeconds(3600), NOW.plusSeconds(3600), money("10"));

            assertThrows(AuctionClosedException.class,
                    () -> bidService.placeBid(closed.getId(), "bidder-1", money("100")));
        }
        assertTrue(events.isEmpty());
    }

    @Test
    void rejectsBeforeStartTime() {
        Auction notStarted = newAuction(AuctionStatus.RUNNING, NOW.plusSeconds(60), NOW.plusSeconds(3600), money("10"));

        assertThrows(AuctionClosedException.class,
                () -> bidService.placeBid(notStarted.getId(), "bidder-1", money("100")));
    }

    @Test
    void rejectsAtOrAfterEndTime() {
        Auction ended = newAuction(AuctionStatus.RUNNING, NOW.minusSeconds(3600), NOW, money("10"));

        assertThrows(AuctionClosedException.class,
                () -> bidService.placeBid(ended.getId(), "bidder-1", money("100")));
    }

    @Test
    void rejectsBidFromSeller() {
        assertThrows(PermissionDeniedException.class,
                () -> bidService.placeBid(auction.getId(), "seller-1", money("100")));

        assertTrue(bidRepository.findByAuctionId(auction.getId()).isEmpty());
    }

    @Test
    void rejectsUnknownAuction() {
        assertThrows(ResourceNotFoundException.class,
                () -> bidService.placeBid("khong-ton-tai", "bidder-1", money("100")));
    }

    @Test
    void rejectsInvalidInput() {
        assertThrows(ValidationException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-1", null));
        assertThrows(ValidationException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-1", BigDecimal.ZERO));
        assertThrows(ValidationException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-1", money("-5")));
        assertThrows(ValidationException.class,
                () -> bidService.placeBid(auction.getId(), " ", money("100")));
        assertThrows(ValidationException.class,
                () -> bidService.placeBid(null, "bidder-1", money("100")));
    }

    @Test
    void failingListenerDoesNotBreakAcceptedBid() {
        publisher.addListener(update -> {
            throw new IllegalStateException("listener lỗi");
        });

        bidService.placeBid(auction.getId(), "bidder-1", money("100"));

        assertEquals("bidder-1", auction.getLeadingBidderId());
        assertEquals(1, events.size());
    }

    @Test
    void concurrentBidsKeepStateConsistent() throws Exception {
        Auction concurrent = newAuction(AuctionStatus.RUNNING, NOW.minusSeconds(3600),
                NOW.plusSeconds(3600), BigDecimal.ONE);

        int bidders = 50;
        ExecutorService pool = Executors.newFixedThreadPool(16);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();

        for (int i = 1; i <= bidders; i++) {
            BigDecimal amount = new BigDecimal(100 + i);
            String bidderId = "bidder-" + i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    bidService.placeBid(concurrent.getId(), bidderId, amount);
                    return true;
                } catch (InvalidBidException e) {
                    return false;
                }
            }));
        }

        start.countDown();

        int accepted = 0;
        for (Future<Boolean> result : results) {
            if (result.get(10, TimeUnit.SECONDS)) {
                accepted++;
            }
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        List<Bid> history = bidRepository.findByAuctionId(concurrent.getId());

        assertEquals(accepted, history.size());
        assertEquals(accepted, events.size());
        assertEquals(0, money("150").compareTo(concurrent.getCurrentPrice()));
        assertEquals("bidder-50", concurrent.getLeadingBidderId());
        assertEquals(0, history.get(history.size() - 1).getAmount().compareTo(concurrent.getCurrentPrice()));
        for (int i = 1; i < history.size(); i++) {
            assertTrue(history.get(i).getAmount().compareTo(history.get(i - 1).getAmount()) > 0);
        }
    }
}