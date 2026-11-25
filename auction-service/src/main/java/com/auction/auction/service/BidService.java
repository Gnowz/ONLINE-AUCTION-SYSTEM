package com.auction.auction.service;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.BidRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.exception.PermissionDeniedException;
import com.auction.common.exception.ResourceNotFoundException;
import com.auction.common.exception.ValidationException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionUpdate;
import com.auction.common.model.Bid;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

public class BidService {
    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final AuctionLockManager lockManager;
    private final AuctionEventPublisher eventPublisher;
    private final Clock clock;

    public BidService(AuctionRepository auctionRepository, BidRepository bidRepository,
                      AuctionLockManager lockManager, AuctionEventPublisher eventPublisher) {
        this(auctionRepository, bidRepository, lockManager, eventPublisher, Clock.systemUTC());
    }

    public BidService(AuctionRepository auctionRepository, BidRepository bidRepository,
                      AuctionLockManager lockManager, AuctionEventPublisher eventPublisher, Clock clock) {
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
        this.bidRepository = Objects.requireNonNull(bidRepository);
        this.lockManager = Objects.requireNonNull(lockManager);
        this.eventPublisher = Objects.requireNonNull(eventPublisher);
        this.clock = Objects.requireNonNull(clock);
    }

    public Bid placeBid(String auctionId, String bidderId, BigDecimal amount) {
        validateInput(auctionId, bidderId, amount);

        ReentrantLock lock = lockManager.lockFor(auctionId);
        Bid bid;
        AuctionUpdate update;

        lock.lock();
        try {
            Auction auction = auctionRepository.findById(auctionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiên đấu giá: " + auctionId));
            Instant now = clock.instant();

            validateAuctionAcceptsBids(auction, now);

            if (bidderId.equals(auction.getSellerId())) {
                throw new PermissionDeniedException("Người bán không được đặt giá sản phẩm của chính mình");
            }

            validateAmount(auction, amount);

            bid = bidRepository.save(new Bid(auctionId, bidderId, amount));
            auction.setCurrentPrice(amount);
            auction.setLeadingBidderId(bidderId);
            auctionRepository.save(auction);

            update = new AuctionUpdate(auction.getId(), auction.getCurrentPrice(),
                    auction.getLeadingBidderId(), auction.getStatus(), now);
        } finally {
            lock.unlock();
        }

        eventPublisher.publish(update);
        return bid;
    }

    public List<Bid> getBidHistory(String auctionId) {
        if (auctionId == null || auctionId.isBlank()) {
            throw new ValidationException("auctionId không được để trống");
        }
        return List.copyOf(bidRepository.findByAuctionId(auctionId));
    }

    private void validateInput(String auctionId, String bidderId, BigDecimal amount) {
        if (auctionId == null || auctionId.isBlank()) {
            throw new ValidationException("auctionId không được để trống");
        }
        if (bidderId == null || bidderId.isBlank()) {
            throw new ValidationException("bidderId không được để trống");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new ValidationException("Giá đặt phải là số dương");
        }
    }

    private void validateAuctionAcceptsBids(Auction auction, Instant now) {
        if (auction.getStatus() != AuctionStatus.RUNNING) {
            throw new AuctionClosedException("Phiên đấu giá không ở trạng thái cho phép đặt giá");
        }
        if (now.isBefore(auction.getStartTime())) {
            throw new AuctionClosedException("Phiên đấu giá chưa bắt đầu");
        }
        if (!now.isBefore(auction.getEndTime())) {
            throw new AuctionClosedException("Phiên đấu giá đã hết giờ");
        }
    }

    private void validateAmount(Auction auction, BigDecimal amount) {
        BigDecimal current = auction.getCurrentPrice();

        if (auction.getLeadingBidderId() == null) {
            if (amount.compareTo(current) < 0) {
                throw new InvalidBidException("Giá đặt đầu tiên phải từ giá khởi điểm trở lên");
            }
            return;
        }

        BigDecimal step = auction.getMinBidStep() == null ? BigDecimal.ZERO : auction.getMinBidStep();

        if (amount.compareTo(current) <= 0) {
            throw new InvalidBidException("Giá đặt phải cao hơn giá hiện tại");
        }
        if (amount.compareTo(current.add(step)) < 0) {
            throw new InvalidBidException("Giá đặt chưa đạt bước giá tối thiểu");
        }
    }
}