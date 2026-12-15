# Server and Networking

This module contains the TCP transport layer and the application request handler.

- `com.auction.server.network`: socket server, client handlers, request handler contract.
- `com.auction.server`: application-level `AuctionRequestHandler` and production `ServerMain`.

The application entry point composes the user/product services, bidding engine, and file-backed storage.
Run from the repository root after the reactor modules are built:

```bash
mvn -pl server-and-networking -am test
mvn -pl server-and-networking exec:java -Dexec.mainClass=com.auction.server.ServerMain
```

The server listens on port 5000 by default and stores data under `data/`. Pass a port and data directory as arguments to override them.
