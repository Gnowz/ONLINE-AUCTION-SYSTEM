package com.auction.storage.integrity;

import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.AutoBidRepository;
import com.auction.auction.repository.BidRepository;
import com.auction.common.model.Auction;
import com.auction.common.model.AutoBidConfig;
import com.auction.common.model.Bid;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class DataIntegrityChecker {
    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final AutoBidRepository autoBidRepository;

    public DataIntegrityChecker(AuctionRepository auctionRepository, BidRepository bidRepository) {
        this(auctionRepository, bidRepository, null);
    }

    public DataIntegrityChecker(AuctionRepository auctionRepository, BidRepository bidRepository,
                                AutoBidRepository autoBidRepository) {
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
        this.bidRepository = Objects.requireNonNull(bidRepository);
        this.autoBidRepository = autoBidRepository;
    }

    public List<String> check() {
        List<String> problems = new ArrayList<>();
        for (Auction auction : auctionRepository.findAll()) {
            if (auction.getEndTime().isBefore(auction.getStartTime())) {
                problems.add("Auction " + auction.getId() + " has endTime before startTime.");
            }
            List<Bid> bids = bidRepository.findByAuctionId(auction.getId());
            String leader = auction.getLeadingBidderId();
            if (leader == null) {
                if (!bids.isEmpty()) {
                    problems.add("Auction " + auction.getId() + " has bids but no leader.");
                }
            } else if (bids.isEmpty()) {
                problems.add("Auction " + auction.getId() + " has a leader but no bid history.");
            } else {
                Bid last = bids.get(bids.size() - 1);
                if (!leader.equals(last.getBidderId())) {
                    problems.add("Auction " + auction.getId() + " leader mismatch.");
                }
                if (last.getAmount().compareTo(auction.getCurrentPrice()) != 0) {
                    problems.add("Auction " + auction.getId() + " price mismatch.");
                }
                for (int i = 1; i < bids.size(); i++) {
                    if (bids.get(i).getAmount().compareTo(bids.get(i - 1).getAmount()) <= 0) {
                        problems.add("Auction " + auction.getId() + " bid history is not increasing.");
                        break;
                    }
                }
            }

            if (autoBidRepository != null) {
                for (AutoBidConfig config : autoBidRepository.findActiveByAuctionId(auction.getId())) {
                    if (config.getBidderId().equals(auction.getSellerId())) {
                        problems.add("Auction " + auction.getId() + " has an invalid seller auto-bid.");
                    }
                    if (config.getMaxAmount().signum() <= 0) {
                        problems.add("Auction " + auction.getId() + " has a non-positive auto-bid limit.");
                    }
                }
            }
        }
        return problems;
    }
}
