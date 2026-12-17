# ONLINE AUCTION SYSTEM

Java 17 source-compatible, Maven multi-module desktop auction application.
The JavaFX desktop client uses the project's existing newline-delimited JSON over TCP protocol.

## Requirements

- JDK 17 or later (development machine may use JDK 25)
- Maven 3.9 or later
- Network access to Maven Central for the first dependency download

The parent Maven project compiles all modules with `maven.compiler.release=17`. JavaFX stays on the 17.0.21 line to preserve the project's Java 17 baseline. On your machine, run Maven/IntelliJ with JDK 25 selected; JavaFX startup should still be confirmed on that exact local runtime before merge because it could not be launched in this build environment.

## Build and test

Run at the repository root:

```powershell
mvn clean verify
```

For a first local setup before launching modules separately:

```powershell
mvn clean install -DskipTests
```

## Start the server

In IntelliJ IDEA, open `server-and-networking/src/main/java/com/auction/server/ServerMain.java` and run `com.auction.server.ServerMain` with the project JDK. Defaults are port `5000` and data folder `./data`.

Optional first administrator provisioning (PowerShell; use a strong password):

```powershell
$env:AUCTION_ADMIN_USERNAME = "auctionadmin"
$env:AUCTION_ADMIN_PASSWORD = "ChangeThisToAStrongPassword123!"
$env:AUCTION_ADMIN_EMAIL = "admin@example.com"
```

Run the server once. The account is written to the existing `users.dat` store with a PBKDF2 password hash. After successful provisioning, the environment values can be removed; the account persists. In IntelliJ, the same values can be entered in **Run → Edit Configurations → Environment variables** for `ServerMain`. Do not commit real credentials or the `data` folder.

## Start the JavaFX client

After `mvn clean install -DskipTests` succeeds, run from the repository root:

```powershell
mvn -f client/pom.xml javafx:run
```

Default server endpoint: `127.0.0.1:5000`. It can be overridden with:

```powershell
mvn -f client/pom.xml javafx:run -Dauction.host=127.0.0.1 -Dauction.port=5000
```

Keep the server console open while using the client.

## Implemented client/server features

- Login and registration for BIDDER / SELLER.
- Dashboard and marketplace populated from `GET_AUCTIONS` and `GET_PRODUCTS`.
- Product detail using `GET_PRODUCT`, client-side search/filter/sort, countdowns.
- Bid placement and `BID_UPDATED` notifications.
- Bid history through the existing `GET_BID_HISTORY` enum and `BidService.getBidHistory()` implementation.
- Seller product create/update/delete and auction creation.
- Profile update and password change, with authenticated server-side validation.
- Admin user listing/deletion (accounts with seller records are protected), unlisted-product moderation, cancellation of upcoming auctions, and live system overview.
- Admin account can be provisioned securely through environment variables; no hard-coded default credentials are included.

## Intentional limitations

- Product models do not contain an image URL/upload field. The client uses typographic category covers rather than fake photos; adding product-image storage would require a schema/storage change and is not included.
- Admins can cancel only upcoming `OPEN` auctions. Running/finished sessions are read-only to avoid destructive changes to active bid records.
- Seller accounts with existing product or auction records cannot be deleted; this preserves seller references and marketplace history. Remove eligible unlisted products first where appropriate.
- Admin cannot remove a product already linked to any auction; the current data model has no unlink/archive operation.
- There is no bid-history deletion or auction-history mutation feature.

## TCP protocol

The client uses the existing `SocketClient`, `MessageListener`, `Request`, `Response`, and `JsonCodec` classes. Each request is one JSON line; each response/event is one JSON line. Network calls are asynchronous from JavaFX controllers, and UI updates are dispatched on the JavaFX Application Thread.


## Product photos and refreshed interface

The desktop client includes a refreshed Aurelia visual theme, product-photo previews in the seller inventory, and product images on marketplace auction cards. Sellers can choose a PNG, JPG/JPEG, or WebP image while creating or editing a product (maximum file size: 1 MB). The image is sent to the server as Base64 and persisted with the serialized product record, so no separate image server or database is required. Removing the image in the product form clears it on save.

To run the updated application, build from the repository root with `mvn clean install -DskipTests`, start `com.auction.server.ServerMain`, then launch the JavaFX client with `mvn -f client/pom.xml javafx:run`.
