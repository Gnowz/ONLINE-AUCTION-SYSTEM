package com.auction.storage.integrity;

import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.BidRepository;
import com.auction.common.model.Auction;
import com.auction.common.model.Bid;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class DataIntegrityChecker {
    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;

    public DataIntegrityChecker(AuctionRepository auctionRepository, BidRepository bidRepository) {
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
        this.bidRepository = Objects.requireNonNull(bidRepository);
    }

    public List<String> check() {
        List<String> problems = new ArrayList<>();
        for (Auction auction : auctionRepository.findAll()) {
            List<Bid> bids = bidRepository.findByAuctionId(auction.getId());
            String leader = auction.getLeadingBidderId();
            if (leader == null) {
                if (!bids.isEmpty()) problems.add("Auction " + auction.getId() + " has bids but no leader.");
                continue;
            }
            if (bids.isEmpty()) {
                problems.add("Auction " + auction.getId() + " has a leader but no bid history.");
                continue;
            }
            Bid last = bids.get(bids.size() - 1);
            if (!leader.equals(last.getBidderId())) problems.add("Auction " + auction.getId() + " leader mismatch.");
            if (last.getAmount().compareTo(auction.getCurrentPrice()) != 0) problems.add("Auction " + auction.getId() + " price mismatch.");
            for (int i = 1; i < bids.size(); i++) {
                if (bids.get(i).getAmount().compareTo(bids.get(i - 1).getAmount()) <= 0) {
                    problems.add("Auction " + auction.getId() + " bid history is not increasing.");
                    break;
                }
            }
        }
        return problems;
    }
}
