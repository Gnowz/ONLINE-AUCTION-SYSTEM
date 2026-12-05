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
            checkAuction(auction, problems);
        }
        return problems;
    }

    private void checkAuction(Auction auction, List<String> problems) {
        List<Bid> bids = bidRepository.findByAuctionId(auction.getId());
        String leader = auction.getLeadingBidderId();

        if (leader == null) {
            if (!bids.isEmpty()) {
                problems.add("Phiên " + auction.getId() + " có lịch sử đặt giá nhưng không có người dẫn đầu");
            }
            return;
        }

        if (bids.isEmpty()) {
            problems.add("Phiên " + auction.getId() + " có người dẫn đầu nhưng không có lịch sử đặt giá");
            return;
        }

        Bid last = bids.get(bids.size() - 1);
        if (!leader.equals(last.getBidderId())) {
            problems.add("Phiên " + auction.getId() + ": người dẫn đầu không khớp với lượt đặt giá cuối");
        }
        if (last.getAmount().compareTo(auction.getCurrentPrice()) != 0) {
            problems.add("Phiên " + auction.getId() + ": giá hiện tại không khớp với lượt đặt giá cuối");
        }
        for (int i = 1; i < bids.size(); i++) {
            if (bids.get(i).getAmount().compareTo(bids.get(i - 1).getAmount()) <= 0) {
                problems.add("Phiên " + auction.getId() + ": lịch sử đặt giá không tăng dần");
                break;
            }
        }
    }
}