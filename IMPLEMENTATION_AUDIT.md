# Engineering Modernization & Verification Report (Java 25 + OpenJFX 25.0.5.1)

## 1. Summary of Architectural Upgrades

- **Java 25 & OpenJFX 25.0.5.1 Upgrade**: Root reactor and all 7 Maven modules upgraded to `maven.compiler.release = 25`, OpenJFX `25.0.5.1` (with `windows-x64` native classifier profile and `jpackage-input` staging), Gson `2.13.1`, and JUnit Jupiter `5.14.5` without introducing restrictive `module-info.java` descriptors.
- **Server-Side Proxy Bidding (`ProxyBidEngine`)**: Added `AutoBidConfig` (`autobids.dat`), `BidType` (`MANUAL`, `AUTO`), `AutoBidRepository`, `FileAutoBidRepository`, and `ProxyBidEngine`. Supports `SET_AUTO_BID`, `UPDATE_AUTO_BID`, `CANCEL_AUTO_BID`, and `GET_MY_AUTO_BID` with deterministic earliest-sequence tie-breaking and strict redaction of private `maxAmount` values from public responses, logs, and broadcasts.
- **Per-Auction Concurrency & Persistence Hardening**: Upgraded `AuctionLockManager` with reference-counted `withLock`, added request-ID idempotency protection, upgraded `FileStorageService` with unique `.tmp` + `fsync` + `.bak` recovery, and implemented in-memory rollback across all `File*Repository` classes and `BidService` on I/O failures.
- **Anti-Sniping & Server-Owned Lifecycle Scheduler**: Implemented `AntiSnipingPolicy` (default `30s` window / `120s` extension via injected `Clock`, `AUCTION_EXTENDED` broadcast) and `AuctionLifecycleScheduler` tied directly to server startup/shutdown and synchronized through `AuctionLockManager`.
- **JavaFX 25 UI Redesign & `AuctionDetailDialog` Fix**: Rebuilt all 8 views and stylesheets (`app.css`), introduced `CountdownPulse` (shared 1s timer), `ImageCache`, `AppConfigService` (`auction.properties` supporting `SELECT`, `HOST`, `JOIN`), connection diagnostics without silent fallback servers, and `AuctionDetailPane` (`BorderPane` with virtualized `ListView` for 1,000+ bids, permanently pinned bottom manual + private Auto-Bid controls, Enter-key submission, and in-flight duplicate guard).
- **AppData Storage Migration & Windows `jpackage` Distribution**: Added `DataDirectoryManager` (`%LOCALAPPDATA%\OnlineAuctionSystem\data` with timestamped backup migration from legacy `./data`) and `packaging/package-windows.ps1` + `AuctionClientLauncher` + `aurelia-icon.ico`.

## 2. Automated Verification Executed

All 7 Maven modules were compiled and verified under **JDK 25.0.5.1-LTS** and **Apache Maven 3.9.9** (`mvn clean verify`), including headless/virtual-framebuffer X11 execution (`Xvfb`) of live JavaFX 25 scenes and dialogs:

- `user-and-product`: Registration, PBKDF2 hashing, role authorization, and product CRUD/update tests.
- `engine`: Manual bidding, proxy auto-bidding (single, multi-bidder, equal-limit ties, manual-vs-auto, ceiling updates/cancellations), anti-sniping extensions, 60-thread single-auction & parallel multi-auction concurrency stress tests, and repository I/O failure rollback tests.
- `storage`: Atomic persistence, `.bak` corruption recovery, `AutoBidConfig` privacy redaction, `DataIntegrityChecker`, and `DataDirectoryManager` legacy `./data` migration + backup verification.
- `server-and-networking`: `SocketServer` lifecycle/port release, `AuctionRequestHandler` authorization & privacy checks, request-ID idempotency, malformed JSON resilience, and `AuctionLifecycleScheduler` transitions.
- `client`: Live JavaFX 25 UI tests verifying `auction.properties` modes, `JOIN` failure non-fallback behavior, `AuctionDetailPane` layout with 1,200+ bid history entries, pinned bottom controls, Enter-key submission, duplicate click lock, Auto-Bid submission, and Vietnam timezone (`Asia/Ho_Chi_Minh`) to UTC conversion.
- `integration-tests`: End-to-end multi-client Host + 3 TCP Join clients competing concurrently with manual bids, proxy auto-bids, anti-sniping extension, client reconnection, and post-shutdown `DataIntegrityChecker` audit.
