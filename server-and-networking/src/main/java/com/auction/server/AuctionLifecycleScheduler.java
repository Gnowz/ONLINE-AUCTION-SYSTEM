package com.auction.server;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.repository.AuctionRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.model.Auction;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * Authoritative server-side lifecycle scheduler advancing auctions from {@code OPEN -> RUNNING}
 * and {@code RUNNING -> FINISHED} using the injected UTC {@link Clock} and per-auction
 * {@link AuctionLockManager} synchronization so transitions can never race concurrent bids
 * or anti-sniping extensions.
 */
public final class AuctionLifecycleScheduler implements AutoCloseable {
    private final AuctionRepository auctionRepository;
    private final AuctionLockManager lockManager;
    private final Clock clock;
    private final BiConsumer<String, Auction> transitionPublisher;
    private final long checkIntervalMillis;
    private final ScheduledExecutorService executor;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private volatile boolean closed;

    public AuctionLifecycleScheduler(AuctionRepository auctionRepository,
                                     AuctionLockManager lockManager,
                                     Clock clock,
                                     BiConsumer<String, Auction> transitionPublisher) {
        this(auctionRepository, lockManager, clock, transitionPublisher, 500L);
    }

    public AuctionLifecycleScheduler(AuctionRepository auctionRepository,
                                     AuctionLockManager lockManager,
                                     Clock clock,
                                     BiConsumer<String, Auction> transitionPublisher,
                                     long checkIntervalMillis) {
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
        this.lockManager = Objects.requireNonNull(lockManager);
        this.clock = Objects.requireNonNull(clock);
        this.transitionPublisher = Objects.requireNonNull(transitionPublisher);
        this.checkIntervalMillis = Math.max(50L, checkIntervalMillis);
        this.executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "auction-lifecycle-scheduler");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void start() {
        if (closed || !started.compareAndSet(false, true)) {
            return;
        }
        executor.scheduleWithFixedDelay(() -> {
            if (closed) {
                return;
            }
            try {
                evaluateAll(true);
            } catch (RuntimeException failure) {
                System.err.println("Auction lifecycle scheduler tick failed: " + failure.getMessage());
            }
        }, checkIntervalMillis, checkIntervalMillis, TimeUnit.MILLISECONDS);
    }

    public void evaluateAll(boolean publishEvents) {
        if (closed) {
            return;
        }
        List<Auction> snapshot = auctionRepository.findAll();
        for (Auction candidate : snapshot) {
            AuctionStatus status = candidate.getStatus();
            if (status == AuctionStatus.OPEN || status == AuctionStatus.RUNNING) {
                evaluateOne(candidate.getId(), publishEvents);
            }
        }
    }

    public Auction evaluateOne(String auctionId, boolean publishEvents) {
        record Transition(String eventType, Auction updated) {
        }
        Transition result = lockManager.withLock(auctionId, () -> {
            Auction latest = auctionRepository.findById(auctionId).orElse(null);
            if (latest == null) {
                return null;
            }
            Instant now = clock.instant();
            AuctionStatus status = latest.getStatus();
            if ((status == AuctionStatus.OPEN || status == AuctionStatus.RUNNING)
                    && !now.isBefore(latest.getEndTime())) {
                latest.setStatus(AuctionStatus.FINISHED);
                auctionRepository.save(latest);
                return new Transition("AUCTION_COMPLETED", latest.copy());
            }
            if (status == AuctionStatus.OPEN && !now.isBefore(latest.getStartTime())) {
                latest.setStatus(AuctionStatus.RUNNING);
                auctionRepository.save(latest);
                return new Transition("AUCTION_UPDATED", latest.copy());
            }
            return new Transition(null, latest.copy());
        });

        if (result == null) {
            return null;
        }
        if (publishEvents && result.eventType() != null) {
            transitionPublisher.accept(result.eventType(), result.updated());
        }
        return result.updated();
    }

    public boolean isRunning() {
        return started.get() && !closed;
    }

    @Override
    public void close() {
        closed = true;
        executor.shutdownNow();
        try {
            executor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
