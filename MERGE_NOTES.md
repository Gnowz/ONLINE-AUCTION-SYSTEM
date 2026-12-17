# Merge candidate: JavaFX premium client and auction platform API completion

## Candidate contents

This archive contains the full multi-module project, based on the supplied `ONLINE-AUCTION-SYSTEM-dev` source, with the JavaFX client and targeted backend fixes/additions. It is intended for review and later integration into `dev`; no Git operation has been performed.

## Changes

- Added the JavaFX/FXML premium desktop client under `client` and retained the existing TCP socket / newline-delimited JSON protocol.
- Fixed the existing `UserManager.updateUserProfile` compile issue by adding the missing `User.setUsername` mutator.
- Added enum/handler support for the existing product requests and bid history so client requests use declared commands.
- Added authenticated self-service profile update and password change endpoints.
- Added Admin-only user listing/deletion, safe product deletion for products not linked to auctions, and cancellation of upcoming `OPEN` auctions.
- Added safe initial Admin provisioning through environment variables; no default credentials are embedded.
- Improved client connection timeout, disconnection detection, and stale-connection recovery.
- Fixed a JavaFX compile error reported by the first real Maven run: replaced the invalid `Pos.BASELINE_CENTER_LEFT` enum constant in `AuctionCardFactory` with `Pos.CENTER_LEFT`.
- Added handler tests for profile/password changes, bid history, and Admin actions.

## Data and safety boundaries

- No database or file-storage format migration was introduced.
- No product image field or upload pipeline was invented because the existing product model and storage schema have no image contract.
- Products linked to auctions cannot be deleted. Seller accounts with existing product or auction records cannot be deleted, preserving marketplace references and bid history.
- Administrators cannot delete their own account or another Admin account. Only upcoming `OPEN` auctions can be canceled.
- The client does not send `GET_BID_HISTORY` until the matching server handler is present in this candidate.

## Build and run

Requirements: JDK 17+ (JDK 25 is supported), Maven 3.9+, and Maven Central access for first-time dependency resolution. Source/bytecode target remains Java 17; JavaFX stays on 17.0.21 to preserve compatibility with team members using JDK 17.

```powershell
mvn clean verify
```

To build/install internal modules before launching the app:

```powershell
mvn clean install -DskipTests
```

Start `com.auction.server.ServerMain` from `server-and-networking` (defaults: port 5000, `./data`), then launch the JavaFX app:

```powershell
mvn -f client/pom.xml javafx:run
```

For initial Admin provisioning, set `AUCTION_ADMIN_USERNAME`, `AUCTION_ADMIN_PASSWORD` (8–1024 characters), and `AUCTION_ADMIN_EMAIL` in the Server process environment before its first start. See `README.md` for the PowerShell example.

## Validation status

- POM and FXML XML parsing: checked.
- The user-provided Maven log confirms `common`, `engine`, `user-and-product`, `storage`, and `server-and-networking` compiled; the logged tests passed (13 engine, 15 user/product, 8 server handler). The client then failed on the invalid `Pos.BASELINE_CENTER_LEFT` constant; that exact source error is fixed in this archive.
- FXML controller, field ID, and event handler references: checked.
- All 8 FXML files and all project POM/XML files parse successfully; controller, `fx:id`, and FXML action-handler references were checked.
- Backend main and test sources compile with `javac --release 17` against temporary minimal Gson/JUnit API stubs; client network/session classes also compile against those Gson stubs. The JavaFX source files pass the JDK parser, but JavaFX type-checking was not possible without downloaded JavaFX artifacts.
- A lightweight local runner executed 36 backend test methods (existing user/product/engine tests plus networking-handler tests) with 36 passing. It used a minimal local Gson/JUnit compatibility layer; this is not a Maven/Surefire run and does not validate actual Gson JSON encoding/decoding.
- `ServerMain` started successfully and bound an ephemeral localhost port in a short smoke test. This checked application composition and server socket startup, not a real client JSON exchange.
- The patched archive has not yet been re-run through Maven/Surefire in this environment. Actual JavaFX runtime launch and end-to-end TCP/JSON flow also remain to be verified. Run `mvn clean verify` with JDK 25 and Maven 3.9+ on the development machine before merging.
- No Git checkout, reset, rebase, commit, push, or merge was performed. The supplied ZIP did not contain `.git`, so branch status/diff cannot be reported from this archive.
