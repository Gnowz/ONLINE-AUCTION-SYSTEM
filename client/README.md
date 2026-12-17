# JavaFX desktop client

The `client` module contains the Aurelia premium desktop interface. It uses the existing `SocketClient`, `MessageListener`, shared `Request` / `Response` objects, and the server's newline-delimited JSON-over-TCP protocol.

## Requirements

- JDK 17 or later; JDK 25 is supported as the development JDK
- Maven 3.9+
- Auction server listening on `127.0.0.1:5000` by default

The project source/bytecode target remains Java 17 for compatibility with team members using JDK 17. JavaFX is pinned to `17.0.21` to preserve that baseline. Use JDK 25 for Maven/IntelliJ on your machine; this archive could not launch the JavaFX runtime in the packaging environment, so confirm the first UI startup locally before merging.

## Build

From the repository root:

```powershell
mvn clean install -DskipTests
```

To run the test suite:

```powershell
mvn clean verify
```

The first build requires Maven Central access to resolve JavaFX, Gson, JUnit and Maven plugin dependencies.

## Start the server

Run `com.auction.server.ServerMain` from `server-and-networking` in IntelliJ. Defaults: port `5000`, data directory `./data`. Start the server before signing in or registering.

To provision an initial administrator account, set all three variables before starting the server:

```powershell
$env:AUCTION_ADMIN_USERNAME = "auctionadmin"
$env:AUCTION_ADMIN_PASSWORD = "ChangeThisToAStrongPassword123!"
$env:AUCTION_ADMIN_EMAIL = "admin@example.com"
```

The server persists that account through the existing user repository with a PBKDF2 password hash. No default credentials are hard-coded. Once persisted, the environment variables are no longer needed. IntelliJ users can set the same variables in **Run → Edit Configurations → Environment variables** for `ServerMain`.

## Run the JavaFX client

After the root `mvn clean install -DskipTests` completes, run:

```powershell
mvn -f client/pom.xml javafx:run
```

Default endpoint is `127.0.0.1:5000`; override it with:

```powershell
mvn -f client/pom.xml javafx:run -Dauction.host=127.0.0.1 -Dauction.port=5000
```

Do not run the JavaFX goal directly against only the client module before the internal Maven artifacts have been installed. The root install step puts `common` and the other required modules in the local Maven repository.

## Connected operations

- `LOGIN`, `REGISTER`, `LOGOUT`
- `UPDATE_PROFILE`, `CHANGE_PASSWORD`
- `GET_AUCTIONS`, `GET_PRODUCTS`, `GET_PRODUCT`
- `GET_BID_HISTORY`, `PLACE_BID`
- `CREATE_PRODUCT`, `UPDATE_PRODUCT`, `DELETE_PRODUCT`, `CREATE_AUCTION`
- Admin-only `GET_USERS`, `DELETE_USER`, `ADMIN_DELETE_PRODUCT`, `ADMIN_CANCEL_AUCTION`
- Server push event `BID_UPDATED`

All command names are defined in `common/CommandType` and handled by `AuctionRequestHandler`. The client does not send guessed command names.
