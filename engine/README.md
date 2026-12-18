# Auction Engine (`engine`)

The `engine` module encapsulates authoritative bidding rules, proxy bidding resolution, per-auction concurrency control, anti-sniping extensions, and post-commit domain events:

- **`AuctionLockManager`** — Reference-counted per-auction `ReentrantLock` manager (`withLock(auctionId, ...)` and backward-compatible `lockFor(auctionId)`), ensuring strict serialization within an auction and lock-free parallelism across distinct auctions.
- **`ProxyBidEngine`** — Dedicated deterministic automatic/proxy bidding engine supporting multiple competing auto-bidders and manual-vs-auto competition without uncontrolled manual-bid loops. Preserves private ceilings separately from public bid records and breaks equal-ceiling ties by earliest registration sequence.
- **`AntiSnipingPolicy`** — Configurable late-bid window (default `30s`) and extension duration (default `120s`) evaluated against the injected `Clock`.
- **`BidService`** — Atomic execution of manual bids (`placeBid`) and private proxy configurations (`configureAutoBid`, `cancelAutoBid`, `getAutoBidConfig`), request-ID idempotency deduplication, state rollback on repository failure, and post-lock `AuctionEventPublisher` notification.
