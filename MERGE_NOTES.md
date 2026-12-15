# Merge candidate for `dev`

## Source archives
- `ONLINE-AUCTION-SYSTEM-dev.zip` (base)
- `ONLINE-AUCTION-SYSTEM-feature-aution-engine-module.zip`
- `ONLINE-AUCTION-SYSTEM-feature-server-and-networking-module.zip`
- `ONLINE-AUCTION-SYSTEM-feature-users-and-products-module (1).zip`

## Module layout
`common`, `user-and-product`, `engine`, `server-and-networking`, `client`, `storage`, `integration-tests`. This follows the refactor plan's four application modules plus supporting common/storage/test modules.

## Integration choices
- `common` remains the single source of shared domain models; UUID String IDs are retained.
- The selected user feature is adapted to the shared User/Admin/Bidder/Seller models. The duplicate integer-ID model classes from that feature are not copied into `common`.
- Protocol DTOs are placed in `common`; server runtime classes stay in `server-and-networking`; `SocketClient` and `MessageListener` are placed in `client`.
- The networking worker pool is bounded, and socket client connections reject repeated `connect()` calls on the same active instance.
- Existing `dev` support modules (`storage`, `client`, `integration-tests`) are retained, with Maven dependencies wired to the target layout.

## Known gaps from supplied source
- Product CRUD was not present in the supplied user feature archive.
- The supplied engine archive has repository/listener interfaces and `AuctionUpdate`; the existing `feature/bidding-system` branch contributes `BidService`, `AuctionLockManager`, `AuctionEventPublisher`, in-memory test repositories and `BidServiceTest`. The auction lifecycle owner (`AuctionService`) and scheduler are still absent.
- Networking still uses `DemoRequestHandler`; PLACE_BID is only demo behavior, not a real engine call.
- JavaFX GUI classes and persistence implementation were not present in the supplied `dev` archive.

## Apply to a local `dev` clone (PowerShell)
1. Extract this ZIP to a temporary folder.
2. In the extracted `ONLINE-AUCTION-SYSTEM` folder, run `Set-ExecutionPolicy -Scope Process Bypass` if needed, then `./apply-to-dev.ps1 -RepoPath "C:/path/to/ONLINE-AUCTION-SYSTEM"`.
3. In the clone, run `mvn clean verify`, review `git status`, then `git add -A`, commit, and `git push origin dev`.

The helper removes only the five superseded module directories listed above and copies the candidate files; it does not run Git commands or push anything.

## Validation
- Maven reactor metadata and module references were checked locally.
- Java 17 source and test code passed a `javac --release 17` syntax/type check using temporary minimal Gson/JUnit API stubs. A lightweight local runner executed 24 user/engine tests successfully; this is not a Maven/Surefire run and does not validate actual Gson serialization.
- This environment has Java 21 but no Maven executable and no cached Maven/Gson/JUnit artifacts, so `mvn clean verify` could not be run here. Run it with JDK 17+ and Maven 3.9+ after extracting into a clone of `dev`.


## Product service and application server integration

- `ItemRepository` and `ProductService` were added under `user-and-product` in the `com.auction.product` package.
- `UserRepository` was added to the same module to provide the persistence contract used by product and server services.
- `AuctionRequestHandler` and the application composition root `com.auction.server.ServerMain` were added under `server-and-networking`.
- The file-backed `StorageContext` and repository implementations were added under `storage`.
- The request handler uses the selected stateless `UserManager` API and authenticates persisted accounts through `UserRepository` plus `PasswordHasher`.
- The old network-package `ServerMain` remains as a compatibility launcher delegating to the application entry point.
