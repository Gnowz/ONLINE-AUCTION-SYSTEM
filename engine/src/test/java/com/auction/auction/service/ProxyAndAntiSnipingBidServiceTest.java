package com.auction.auction.service;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.config.AntiSnipingPolicy;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.AutoBidRepository;
import com.auction.auction.repository.DefaultInMemoryAutoBidRepository;
import com.auction.auction.support.InMemoryAuctionRepository;
import com.auction.auction.support.InMemoryBidRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.enums.BidType;
import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.AuctionException;
import com.auction.common.exception.ErrorCode;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.exception.PermissionDeniedException;
import com.auction.common.exception.ResourceNotFoundException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionUpdate;
import com.auction.common.model.AutoBidConfig;
import com.auction.common.model.Bid;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class ProxyAndAntiSnipingBidServiceTest {
    private MutableClock clock;
    private InMemoryAuctionRepository auctionRepository;
    private InMemoryBidRepository bidRepository;
    private AutoBidRepository autoBidRepository;
    private AuctionLockManager lockManager;
    private AuctionEventPublisher eventPublisher;
    private List<AuctionUpdate> publishedEvents;
    private BidService bidService;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-18T21:00:00Z"));
        auctionRepository = new InMemoryAuctionRepository();
        bidRepository = new InMemoryBidRepository();
        autoBidRepository = new DefaultInMemoryAutoBidRepository();
        lockManager = new AuctionLockManager();
        eventPublisher = new AuctionEventPublisher();
        publishedEvents = new CopyOnWriteArrayList<>();
        eventPublisher.addListener(publishedEvents::add);
        bidService = new BidService(
                auctionRepository, bidRepository, autoBidRepository,
                lockManager, eventPublisher, clock, AntiSnipingPolicy.ofSeconds(30, 120));
    }

    private Auction createLiveAuction(String startingPrice, String step, Instant start, Instant end) {
        Auction a = new Auction("item-1", "seller-1", new BigDecimal(startingPrice),
                new BigDecimal(step), start, end);
        a.setStatus(AuctionStatus.RUNNING);
        auctionRepository.save(a);
        return a;
    }

    @Test
    void proxyBiddingFollowsExactSpecificationExampleAndProtectsPrivateCeiling() {
        Auction auction = createLiveAuction("1000000", "100000",
                clock.instant().minusSeconds(600), clock.instant().plusSeconds(3600));

        // Bidder A configures max 5,000,000 VND -> leads at starting price 1,000,000 VND without exposing max.
        BidService.AutoBidOutcome first = bidService.setAutoBid(
                auction.getId(), "bidder-A", new BigDecimal("5000000"), "req-a1");
        assertTrue(first.priceChanged());
        assertEquals(0, new BigDecimal("1000000").compareTo(first.auctionSnapshot().getCurrentPrice()));
        assertEquals("bidder-A", first.auctionSnapshot().getLeadingBidderId());
        assertFalse(first.privateConfig().toString().contains("5000000"),
                "AutoBidConfig.toString() must redact private maxAmount.");

        // Increasing Bidder A's ceiling when already leading creates zero unnecessary public bids.
        BidService.AutoBidOutcome raised = bidService.updateAutoBid(
                auction.getId(), "bidder-A", new BigDecimal("5000000"), "req-a2");
        assertFalse(raised.priceChanged());
        assertEquals(1, bidService.getBidHistory(auction.getId()).size());

        // Bidder B configures max 7,000,000 VND -> Bidder B wins at 5,100,000 VND (5,000,000 + 100,000).
        BidService.AutoBidOutcome second = bidService.setAutoBid(
                auction.getId(), "bidder-B", new BigDecimal("7000000"), "req-b1");
        assertTrue(second.priceChanged());
        assertEquals("bidder-B", second.auctionSnapshot().getLeadingBidderId());
        assertEquals(0, new BigDecimal("5100000").compareTo(second.auctionSnapshot().getCurrentPrice()));

        List<Bid> history = bidService.getBidHistory(auction.getId());
        assertEquals(2, history.size());
        assertEquals(BidType.AUTO, history.get(0).getBidType());
        assertEquals(BidType.AUTO, history.get(1).getBidType());
        assertEquals(0, new BigDecimal("5100000").compareTo(history.get(1).getAmount()));
    }

    @Test
    void equalMaximumLimitsBreakTiesDeterministicallyByEarliestRegistration() {
        Auction auction = createLiveAuction("1000000", "100000",
                clock.instant().minusSeconds(600), clock.instant().plusSeconds(3600));

        bidService.setAutoBid(auction.getId(), "bidder-early", new BigDecimal("5000000"), null);
        BidService.AutoBidOutcome tied = bidService.setAutoBid(
                auction.getId(), "bidder-late", new BigDecimal("5000000"), null);

        assertEquals("bidder-early", tied.auctionSnapshot().getLeadingBidderId());
        assertEquals(0, new BigDecimal("5000000").compareTo(tied.auctionSnapshot().getCurrentPrice()));
    }

    @Test
    void manualAndAutomaticBiddingCompeteInBothDirectionsAndRespectMaxLimitCap() {
        Auction auction = createLiveAuction("1000000", "100000",
                clock.instant().minusSeconds(600), clock.instant().plusSeconds(3600));

        // 1. Manual bidder leads first at 2,000,000
        bidService.placeBid(auction.getId(), "manual-1", new BigDecimal("2000000"));

        // 2. Auto bidder sets ceiling 5,050,000 -> takes lead at 2,100,000
        BidService.AutoBidOutcome autoTakeover = bidService.setAutoBid(
                auction.getId(), "auto-1", new BigDecimal("5050000"), null);
        assertEquals("auto-1", autoTakeover.auctionSnapshot().getLeadingBidderId());
        assertEquals(0, new BigDecimal("2100000").compareTo(autoTakeover.auctionSnapshot().getCurrentPrice()));

        // 3. Manual bidder bids 5,000,000 (< 5,050,000) -> auto-1 counter-bids capped at 5,050,000 (not 5,100,000!)
        BidService.BidOutcome manualChallenge = bidService.placeBidDetailed(
                auction.getId(), "manual-1", new BigDecimal("5000000"), "req-m2");
        assertTrue(manualChallenge.outbidByAutoBid());
        assertTrue(manualChallenge.autoBidTriggered());
        assertEquals("auto-1", manualChallenge.auctionSnapshot().getLeadingBidderId());
        assertEquals(0, new BigDecimal("5050000").compareTo(manualChallenge.auctionSnapshot().getCurrentPrice()));

        // 4. Cancel auto-bid and verify manual bidder can outbid without further proxy response
        bidService.cancelAutoBid(auction.getId(), "auto-1");
        assertTrue(bidService.getAutoBidForBidder(auction.getId(), "auto-1").isEmpty());
        Bid manualWin = bidService.placeBid(auction.getId(), "manual-1", new BigDecimal("5150000"));
        assertEquals("manual-1", manualWin.getBidderId());
        assertEquals(0, new BigDecimal("5150000").compareTo(manualWin.getAmount()));
    }

    @Test
    void sellerCannotConfigureAutoBidAndInvalidLimitsAreRejected() {
        Auction auction = createLiveAuction("1000000", "100000",
                clock.instant().minusSeconds(600), clock.instant().plusSeconds(3600));

        assertThrows(PermissionDeniedException.class,
                () -> bidService.setAutoBid(auction.getId(), "seller-1", new BigDecimal("5000000"), null));
        assertThrows(InvalidBidException.class,
                () -> bidService.setAutoBid(auction.getId(), "bidder-1", new BigDecimal("900000"), null));
        assertThrows(ResourceNotFoundException.class,
                () -> bidService.updateAutoBid(auction.getId(), "bidder-1", new BigDecimal("2000000"), null));
    }

    @Test
    void antiSnipingExtendsRepeatedlyInsideWindowAndNeverExtendsOnInvalidBids() {
        Instant start = Instant.parse("2026-12-18T21:00:00Z");
        Instant originalEnd = Instant.parse("2026-12-18T22:00:00Z");
        Auction auction = createLiveAuction("1000000", "100000", start, originalEnd);

        // Bid at 21:59:10 (50s left, outside 30s window) -> NO extension
        clock.set(Instant.parse("2026-12-18T21:59:10Z"));
        BidService.BidOutcome early = bidService.placeBidDetailed(
                auction.getId(), "bidder-1", new BigDecimal("1000000"), null);
        assertFalse(early.extended());
        assertEquals(originalEnd, early.auctionSnapshot().getEndTime());

        // Invalid bid at 21:59:45 -> rejected and MUST NOT extend end time
        clock.set(Instant.parse("2026-12-18T21:59:45Z"));
        assertThrows(InvalidBidException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-2", new BigDecimal("1050000")));
        assertEquals(originalEnd, auctionRepository.findById(auction.getId()).orElseThrow().getEndTime());

        // Valid bid at 21:59:45 (15s left) -> extends to 22:02:00
        BidService.BidOutcome ext1 = bidService.placeBidDetailed(
                auction.getId(), "bidder-2", new BigDecimal("1100000"), null);
        assertTrue(ext1.extended());
        assertEquals(Instant.parse("2026-12-18T22:02:00Z"), ext1.auctionSnapshot().getEndTime());
        assertEquals(1, ext1.auctionSnapshot().getExtensionCount());

        // Second valid bid at 22:01:45 (15s left of extended end time) -> extends to 22:04:00
        clock.set(Instant.parse("2026-12-18T22:01:45Z"));
        BidService.BidOutcome ext2 = bidService.placeBidDetailed(
                auction.getId(), "bidder-1", new BigDecimal("1200000"), null);
        assertTrue(ext2.extended());
        assertEquals(Instant.parse("2026-12-18T22:04:00Z"), ext2.auctionSnapshot().getEndTime());
        assertEquals(2, ext2.auctionSnapshot().getExtensionCount());

        // Bid at 22:04:00 -> rejected because auction ended
        clock.set(Instant.parse("2026-12-18T22:04:00Z"));
        assertThrows(AuctionClosedException.class,
                () -> bidService.placeBid(auction.getId(), "bidder-2", new BigDecimal("1300000")));
    }

    @Test
    void persistenceFailureRollsBackBidsAndSuppressesEvents() {
        AtomicBoolean failAuctionSave = new AtomicBoolean(false);
        AuctionRepository faultInjectedAuctions = new AuctionRepository() {
            @Override
            public Auction save(Auction auction) {
                if (failAuctionSave.get()) {
                    throw new AuctionException(ErrorCode.INTERNAL_ERROR, "Simulated disk write failure");
                }
                return auctionRepository.save(auction);
            }
            @Override public Optional<Auction> findById(String id) { return auctionRepository.findById(id); }
            @Override public List<Auction> findAll() { return auctionRepository.findAll(); }
            @Override public List<Auction> findByStatus(AuctionStatus status) { return auctionRepository.findByStatus(status); }
        };

        BidService faultTestedService = new BidService(
                faultInjectedAuctions, bidRepository, autoBidRepository,
                lockManager, eventPublisher, clock, AntiSnipingPolicy.defaults());

        Auction auction = new Auction("item-x", "seller-1", new BigDecimal("500"),
                new BigDecimal("50"), clock.instant().minusSeconds(60), clock.instant().plusSeconds(20));
        auction.setStatus(AuctionStatus.RUNNING);
        auctionRepository.save(auction);

        failAuctionSave.set(true);
        assertThrows(AuctionException.class,
                () -> faultTestedService.placeBid(auction.getId(), "bidder-1", new BigDecimal("500")));

        // Verify zero orphaned bids, zero events, unchanged auction price/endTime
        assertTrue(bidRepository.findByAuctionId(auction.getId()).isEmpty());
        assertTrue(publishedEvents.isEmpty());
        Auction untouched = auctionRepository.findById(auction.getId()).orElseThrow();
        assertNull(untouched.getLeadingBidderId());
        assertEquals(0, untouched.getExtensionCount());
    }

    @Test
    void duplicateRequestIdIsIdempotentAndConcurrentMixedBidsStayConsistent() throws Exception {
        Auction a1 = createLiveAuction("1000", "10",
                clock.instant().minusSeconds(300), clock.instant().plusSeconds(25));
        Auction a2 = createLiveAuction("2000", "20",
                clock.instant().minusSeconds(300), clock.instant().plusSeconds(3600));

        // Duplicate requestId test
        BidService.BidOutcome firstCall = bidService.placeBidDetailed(
                a1.getId(), "bidder-idem", new BigDecimal("1000"), "dup-req-001");
        BidService.BidOutcome duplicateCall = bidService.placeBidDetailed(
                a1.getId(), "bidder-idem", new BigDecimal("1000"), "dup-req-001");
        assertEquals(firstCall.leadingBid().getId(), duplicateCall.leadingBid().getId());
        assertEquals(1, bidService.getBidHistory(a1.getId()).size());

        // 60 concurrent mixed manual + auto-bid tasks across 2 auctions simultaneously
        int tasks = 60;
        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 1; i <= tasks; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                gate.await();
                Auction target = (idx % 2 == 0) ? a1 : a2;
                BigDecimal amount = new BigDecimal(2000 + idx * 50L);
                String bidder = "concurrent-bidder-" + (idx % 15);
                try {
                    if (idx % 3 == 0) {
                        bidService.setAutoBid(target.getId(), bidder, amount, "auto-" + idx);
                    } else {
                        bidService.placeBidDetailed(target.getId(), bidder, amount, "man-" + idx);
                    }
                } catch (InvalidBidException ignored) {
                    // Expected for stale lower concurrent attempts.
                }
                return null;
            }));
        }
        gate.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        // Verify strict history monotonicity and leader/price match on both auctions, plus zero leaked locks
        for (Auction check : List.of(
                auctionRepository.findById(a1.getId()).orElseThrow(),
                auctionRepository.findById(a2.getId()).orElseThrow())) {
            List<Bid> history = bidService.getBidHistory(check.getId());
            assertFalse(history.isEmpty());
            Bid last = history.get(history.size() - 1);
            assertEquals(check.getLeadingBidderId(), last.getBidderId());
            assertEquals(0, check.getCurrentPrice().compareTo(last.getAmount()));
            for (int i = 1; i < history.size(); i++) {
                assertTrue(history.get(i).getAmount().compareTo(history.get(i - 1).getAmount()) > 0);
            }
        }
        assertEquals(0, lockManager.trackedLockCount(),
                "Reference-counted AuctionLockManager must evict all idle non-pinned locks.");
    }

    private static final class MutableClock extends Clock {
        private volatile Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void set(Instant next) {
            this.current = next;
        }

        void advance(Duration delta) {
            this.current = this.current.plus(delta);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return current; }
    }
}
