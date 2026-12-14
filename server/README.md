# Server module

The server module connects the TCP networking module to the user, product,
auction, and storage modules.

The server listens on port `5000` and stores data under `data/` by default.
Pass a port and data directory as arguments to override those defaults.

Requests are newline-delimited JSON. Each request has a `requestId`, a command
name, and a `data` object. Responses include `responseTo`, `success`, `message`,
and `data`.

Supported commands:

| Command | Required data |
| --- | --- |
| `REGISTER` | `username`, `password`, `email`, `role`; sellers also require `shopName` |
| `LOGIN` | `username`, `password` |
| `LOGOUT` | none |
| `GET_PRODUCTS` | none |
| `GET_PRODUCT` | `itemId` |
| `CREATE_PRODUCT` | `type`, `name`, `description`, `startingPrice`, plus category fields |
| `UPDATE_PRODUCT` | `itemId`, `name`, `description`, `startingPrice` |
| `DELETE_PRODUCT` | `itemId` |
| `CREATE_AUCTION` | `itemId`, `startTime`, `endTime`; optional `minBidStep` |
| `GET_AUCTIONS` | none |
| `PLACE_BID` | `auctionId`, `amount` |

Product `type` is `ELECTRONICS` (`brand`, `warrantyMonths`), `ART` (`artist`,
`creationYear`), or `VEHICLE` (`brand`, `manufactureYear`, `mileageKm`). Times
must use ISO-8601 UTC format, for example `2030-01-01T12:00:00Z`.

Only authenticated sellers can create, edit, or delete their own products and
create auctions for them. A product linked to an auction cannot be changed or
deleted. Only authenticated bidders can place bids. Successful bids are
broadcast to connected clients as `BID_UPDATED` events.

The networking module's current `CommandType` enum includes the original
commands only. The server also accepts the documented product update/delete
and auction creation command strings when they are sent in a request's
`command` field.

To run from a clean checkout, first install the reactor modules, then start the
server:

```text
mvn -pl server -am install
mvn -pl server exec:java -Dexec.mainClass=com.auction.server.ServerMain
```

For example, override the defaults with
`-Dexec.args="6000 C:/auction-data"`.
