# Engine

The engine includes the repository/listener contracts from the supplied `feature-aution-engine-module` archive and the implementation from the repository's `feature/bidding-system` branch: `BidService`, `AuctionLockManager`, `AuctionEventPublisher`, plus in-memory test repositories and `BidServiceTest`.

`BidService` validates auction state/time, seller self-bidding, amount/increment, serializes bids per auction, persists bid + auction through repository contracts, uses an injectable `Clock`, and publishes `AuctionUpdate` after the critical section. The lifecycle owner `AuctionService` (OPEN/RUNNING/FINISHED/PAID/CANCELED transitions) and scheduler are still not present in the supplied engine branch, so those remain outstanding.
