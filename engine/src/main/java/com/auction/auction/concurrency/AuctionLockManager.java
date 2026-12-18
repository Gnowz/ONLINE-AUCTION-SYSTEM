package com.auction.auction.concurrency;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Per-auction lock manager guaranteeing serialization of all state transitions on a
 * single auction while allowing distinct auctions to proceed in parallel.
 *
 * <p>Memory lifecycle invariant:
 * Calls through {@link #withLock(String, Supplier)} and {@link #runWithLock(String, Runnable)}
 * use atomic reference counting inside {@link ConcurrentHashMap#compute} and
 * {@link ConcurrentHashMap#computeIfPresent}. An entry is evicted only when zero threads
 * hold or await a reference to its {@link ReentrantLock} and the entry has not been pinned
 * via direct {@link #lockFor(String)} access. This eliminates any race where an in-use lock
 * could be evicted and replaced while threads are acquiring it.
 */
public class AuctionLockManager {
    private final ConcurrentMap<String, LockEntry> locks = new ConcurrentHashMap<>();

    /**
     * Legacy/direct lock accessor. Pins the lock entry so external callers holding a raw
     * {@link ReentrantLock} reference can never experience premature eviction.
     */
    public ReentrantLock lockFor(String auctionId) {
        Objects.requireNonNull(auctionId, "auctionId");
        return locks.compute(auctionId, (id, existing) -> {
            LockEntry entry = existing != null ? existing : new LockEntry();
            entry.pinned = true;
            return entry;
        }).lock;
    }

    /**
     * Executes {@code action} under the per-auction lock and safely releases the map entry
     * once no threads remain queued or active on that auction.
     */
    public <T> T withLock(String auctionId, Supplier<T> action) {
        Objects.requireNonNull(auctionId, "auctionId");
        Objects.requireNonNull(action, "action");
        LockEntry entry = locks.compute(auctionId, (id, existing) -> {
            LockEntry target = existing != null ? existing : new LockEntry();
            target.activeUsers++;
            return target;
        });
        entry.lock.lock();
        try {
            return action.get();
        } finally {
            entry.lock.unlock();
            locks.computeIfPresent(auctionId, (id, current) -> {
                current.activeUsers--;
                return (current.activeUsers == 0 && !current.pinned) ? null : current;
            });
        }
    }

    public void runWithLock(String auctionId, Runnable action) {
        Objects.requireNonNull(action, "action");
        withLock(auctionId, () -> {
            action.run();
            return null;
        });
    }

    public int trackedLockCount() {
        return locks.size();
    }

    private static final class LockEntry {
        private final ReentrantLock lock = new ReentrantLock(true);
        private int activeUsers;
        private boolean pinned;
    }
}
