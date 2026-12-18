# Server and Networking (`server-and-networking`)

This module provides the authoritative TCP server, session management, server-owned auction lifecycle scheduling, and JSON command dispatch:

- **`com.auction.server.network`** — `SocketServer` (256-worker pool, clean accept-thread shutdown), `ClientHandler`, `ClientManager`, and `RequestHandler`.
- **`com.auction.server.session`** — Per-connection `ClientSession` and `SessionManager` ensuring bidder/seller/admin identity is always derived from the authenticated server session rather than client-supplied IDs.
- **`com.auction.server.AuctionLifecycleScheduler`** — Dedicated background scheduler started and stopped with the server lifecycle (independent of client UI polling), acquiring per-auction locks via `AuctionLockManager` before transitioning `OPEN -> RUNNING -> FINISHED` and broadcasting `AUCTION_UPDATED` / `AUCTION_COMPLETED`.
- **`com.auction.server.AuctionRequestHandler` & `ServerMain`** — Production request dispatcher and server bootstrap composing `StorageContext`, `DataDirectoryManager`, `UserManager`, `ProductService`, `BidService`, and `AuctionLifecycleScheduler`.
