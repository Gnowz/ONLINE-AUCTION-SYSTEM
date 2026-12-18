# Aurelia JavaFX 25 Desktop Client (`client`)

The `client` module delivers the modernized **Java 25 + OpenJFX 25.0.5.1** desktop application for the Online Auction System. It connects to the authoritative TCP server over newline-delimited JSON with correlated request IDs and server-pushed realtime broadcasts.

## Entry Points

- `com.auction.client.app.AuctionApp` — JavaFX `Application` subclass used by `javafx-maven-plugin` (`mvn -pl client javafx:run`).
- `com.auction.client.app.AuctionClientLauncher` — Non-`Application` classpath launcher used as the executable JAR `Main-Class`, IntelliJ standard Application runner, and `jpackage` native Windows `.exe` entry point.

## Key Packages & Components

- `com.auction.client.config` — `StartupMode` (`SELECT`, `HOST`, `JOIN`), `AppConfig`, and `AppConfigService` (`auction.properties` persistence, LAN/Radmin VPN IPv4 discovery, wildcard/loopback validation, and TCP probe checks).
- `com.auction.client.network` — `SocketClient` (async correlated requests, 15s `PING` heartbeat, connection state listeners, controlled `reconnectAsync`) and `AuctionApiClient`.
- `com.auction.client.controller` — `MainController`, `LoginController`, `RegisterController`, `DashboardController`, `MarketplaceController`, `SellerController`, `AccountController`, and `AdminController`.
- `com.auction.client.component` — `AuctionCardFactory`, `AuctionDetailPane` & `AuctionDetailDialog` (`BorderPane` layout with virtualized `ListView` bid history, pinned bottom manual + private Auto-Bid controls, Enter-key submission, in-flight lock, and anti-sniping live countdown), `StartupSettingsDialog`.
- `com.auction.client.util` — `CountdownPulse` (single shared 1-second JavaFX `Timeline`), `ImageCache` (bounded Base64 decoded `Image` cache), and `UiUtils` (`BigDecimal` VND formatting, password visibility toggle binder, toast banners, and `dd/MM/yyyy` + `HH:mm` Vietnam timezone helpers).

## Supported Protocol Commands & Events

- **Session & Account**: `PING`, `REGISTER`, `LOGIN`, `LOGOUT`, `UPDATE_PROFILE`, `CHANGE_PASSWORD`, `GET_MY_ACTIVITY`
- **Catalog & Auctions**: `GET_PRODUCTS`, `GET_PRODUCT`, `CREATE_PRODUCT`, `UPDATE_PRODUCT`, `DELETE_PRODUCT`, `GET_AUCTIONS`, `CREATE_AUCTION`, `GET_BID_HISTORY`, `PLACE_BID`
- **Private Proxy Bidding**: `SET_AUTO_BID`, `UPDATE_AUTO_BID`, `CANCEL_AUTO_BID`, `GET_MY_AUTO_BID`
- **Administration**: `GET_USERS`, `DELETE_USER`, `ADMIN_DELETE_PRODUCT`, `ADMIN_CANCEL_AUCTION`, `GET_SYSTEM_STATUS`
- **Realtime Server Events**: `BID_UPDATED`, `AUCTION_EXTENDED`, `AUTO_BID_UPDATED`, `AUCTION_CREATED`, `AUCTION_UPDATED`, `AUCTION_COMPLETED`, `AUCTION_CANCELED`, `PRODUCT_CREATED`, `PRODUCT_UPDATED`, `PRODUCT_DELETED`
