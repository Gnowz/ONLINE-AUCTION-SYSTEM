package com.auction.auction.service;

import com.auction.auction.concurrency.AuctionLockManager;
import com.auction.auction.config.AntiSnipingPolicy;
import com.auction.auction.event.AuctionEventPublisher;
import com.auction.auction.repository.AuctionRepository;
import com.auction.auction.repository.AutoBidRepository;
import com.auction.auction.repository.BidRepository;
import com.auction.auction.repository.DefaultInMemoryAutoBidRepository;
import com.auction.common.enums.AuctionStatus;
import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.PermissionDeniedException;
import com.auction.common.exception.ResourceNotFoundException;
import com.auction.common.exception.ValidationException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionUpdate;
import com.auction.common.model.AutoBidConfig;
import com.auction.common.model.Bid;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public class BidService {
    private static final int MAX_IDEMPOTENCY_KEYS = 4096;

    private final AuctionRepository auctionRepository;
    private final BidRepository bidRepository;
    private final AutoBidRepository autoBidRepository;
    private final AuctionLockManager lockManager;
    private final AuctionEventPublisher eventPublisher;
    private final Clock clock;
    private final AntiSnipingPolicy antiSnipingPolicy;
    private final ProxyBidEngine proxyBidEngine;
    private final Map<String, BidOutcome> processedBidRequests = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, BidOutcome> eldest) {
                    return size() > MAX_IDEMPOTENCY_KEYS;
                }
            });

    public record BidOutcome(
            Bid leadingBid,
            List<Bid> recordedBids,
            Auction auctionSnapshot,
            AuctionUpdate event,
            boolean extended,
            boolean outbidByAutoBid,
            boolean autoBidTriggered
    ) {
    }

    public record AutoBidOutcome(
            AutoBidConfig privateConfig,
            List<Bid> recordedBids,
            Auction auctionSnapshot,
            AuctionUpdate event,
            boolean extended,
            boolean priceChanged
    ) {
    }

    public BidService(AuctionRepository auctionRepository, BidRepository bidRepository,
                      AuctionLockManager lockManager, AuctionEventPublisher eventPublisher) {
        this(auctionRepository, bidRepository, new DefaultInMemoryAutoBidRepository(),
                lockManager, eventPublisher, Clock.systemUTC(), AntiSnipingPolicy.defaults());
    }

    public BidService(AuctionRepository auctionRepository, BidRepository bidRepository,
                      AuctionLockManager lockManager, AuctionEventPublisher eventPublisher, Clock clock) {
        this(auctionRepository, bidRepository, new DefaultInMemoryAutoBidRepository(),
                lockManager, eventPublisher, clock, AntiSnipingPolicy.defaults());
    }

    public BidService(AuctionRepository auctionRepository, BidRepository bidRepository,
                      AutoBidRepository autoBidRepository, AuctionLockManager lockManager,
                      AuctionEventPublisher eventPublisher, Clock clock,
                      AntiSnipingPolicy antiSnipingPolicy) {
        this.auctionRepository = Objects.requireNonNull(auctionRepository);
        this.bidRepository = Objects.requireNonNull(bidRepository);
        this.autoBidRepository = Objects.requireNonNull(autoBidRepository);
        this.lockManager = Objects.requireNonNull(lockManager);
        this.eventPublisher = Objects.requireNonNull(eventPublisher);
        this.clock = Objects.requireNonNull(clock);
        this.antiSnipingPolicy = Objects.requireNonNull(antiSnipingPolicy);
        this.proxyBidEngine = new ProxyBidEngine();
    }

    public Bid placeBid(String auctionId, String bidderId, BigDecimal amount) {
        return placeBidDetailed(auctionId, bidderId, amount, null).leadingBid();
    }

    public BidOutcome placeBidDetailed(String auctionId, String bidderId, BigDecimal amount, String requestId) {
        validateInput(auctionId, bidderId, amount);
        String idempotencyKey = buildIdempotencyKey(auctionId, bidderId, requestId);
        if (idempotencyKey != null) {
            BidOutcome cached = processedBidRequests.get(idempotencyKey);
            if (cached != null) {
                return cached;
            }
        }

        BidOutcome outcome = lockManager.withLock(auctionId, () -> {
            if (idempotencyKey != null) {
                BidOutcome cached = processedBidRequests.get(idempotencyKey);
                if (cached != null) {
                    return cached;
                }
            }

            Auction auction = auctionRepository.findById(auctionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiên đấu giá: " + auctionId));
            Instant now = clock.instant();
            validateAuctionAcceptsBids(auction, now);
            if (bidderId.equals(auction.getSellerId())) {
                throw new PermissionDeniedException("Người bán không được đặt giá sản phẩm của chính mình");
            }

            List<AutoBidConfig> activeAutoBids = autoBidRepository.findActiveByAuctionId(auctionId);
            ProxyBidEngine.ResolutionResult resolution = proxyBidEngine.resolveManualBid(
                    auction, bidderId, amount, activeAutoBids, now, requestId);

            Auction snapshotBefore = auction.copy();
            Optional<AutoBidConfig> ownAutoBefore = autoBidRepository.findByAuctionAndBidder(auctionId, bidderId);
            List<String> savedBidIds = new ArrayList<>();
            List<Bid> persistedBids = new ArrayList<>();

            try {
                for (Bid candidate : resolution.publicBidsToRecord()) {
                    Bid saved = bidRepository.save(candidate);
                    persistedBids.add(saved);
                    savedBidIds.add(saved.getId());
                }

                // If the bidder also had a lower auto-bid ceiling than their manual bid, deactivate it cleanly.
                if (ownAutoBefore.isPresent() && ownAutoBefore.get().isActive()
                        && ownAutoBefore.get().getMaxAmount().compareTo(amount) <= 0) {
                    AutoBidConfig deactivated = ownAutoBefore.get().copy();
                    deactivated.setActive(false);
                    deactivated.setUpdatedAt(now);
                    autoBidRepository.save(deactivated);
                }

                boolean extended = false;
                if (!persistedBids.isEmpty() && antiSnipingPolicy.shouldExtend(now, auction.getEndTime())) {
                    auction.setEndTime(antiSnipingPolicy.computeExtendedEndTime(auction.getEndTime()));
                    auction.incrementExtensionCount();
                    extended = true;
                }

                auction.setCurrentPrice(resolution.newCurrentPrice());
                auction.setLeadingBidderId(resolution.newLeadingBidderId());
                auctionRepository.save(auction);

                AuctionUpdate update = new AuctionUpdate(
                        auction.getId(), auction.getCurrentPrice(), auction.getLeadingBidderId(),
                        auction.getStatus(), now, auction.getEndTime(), extended,
                        auction.getExtensionCount(), resolution.autoBidTriggered());
                Bid leadingBid = persistedBids.get(persistedBids.size() - 1);
                BidOutcome result = new BidOutcome(
                        leadingBid,
                        List.copyOf(persistedBids),
                        auction.copy(),
                        update,
                        extended,
                        !bidderId.equals(auction.getLeadingBidderId()),
                        resolution.autoBidTriggered()
                );
                if (idempotencyKey != null) {
                    processedBidRequests.put(idempotencyKey, result);
                }
                return result;
            } catch (RuntimeException persistenceFailure) {
                rollbackFailedMutation(auction, snapshotBefore, savedBidIds, ownAutoBefore, auctionId, bidderId);
                throw persistenceFailure;
            }
        });

        eventPublisher.publish(outcome.event());
        return outcome;
    }

    public AutoBidOutcome setAutoBid(String auctionId, String bidderId, BigDecimal maxAmount, String requestId) {
        return configureAutoBidInternal(auctionId, bidderId, maxAmount, false, requestId);
    }

    public AutoBidOutcome updateAutoBid(String auctionId, String bidderId, BigDecimal maxAmount, String requestId) {
        return configureAutoBidInternal(auctionId, bidderId, maxAmount, true, requestId);
    }

    private AutoBidOutcome configureAutoBidInternal(String auctionId, String bidderId,
                                                    BigDecimal maxAmount, boolean requireExisting,
                                                    String requestId) {
        validateInput(auctionId, bidderId, maxAmount);

        AutoBidOutcome outcome = lockManager.withLock(auctionId, () -> {
            Auction auction = auctionRepository.findById(auctionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiên đấu giá: " + auctionId));
            Instant now = clock.instant();
            validateAuctionAcceptsBids(auction, now);
            if (bidderId.equals(auction.getSellerId())) {
                throw new PermissionDeniedException("Người bán không được cấu hình đấu giá tự động cho sản phẩm của chính mình");
            }

            Optional<AutoBidConfig> existingOpt = autoBidRepository.findByAuctionAndBidder(auctionId, bidderId);
            if (requireExisting && (existingOpt.isEmpty() || !existingOpt.get().isActive())) {
                throw new ResourceNotFoundException("Chưa có cấu hình đấu giá tự động đang hoạt động cho phiên này");
            }

            proxyBidEngine.validateAutoBidLimit(auction, bidderId, maxAmount);

            AutoBidConfig updatedConfig;
            if (existingOpt.isPresent() && existingOpt.get().isActive()) {
                updatedConfig = existingOpt.get().copy();
                // Keep original priority order when lowering/keeping limit; assign new order when raising limit.
                if (maxAmount.compareTo(updatedConfig.getMaxAmount()) > 0) {
                    updatedConfig.setRegistrationOrder(autoBidRepository.nextRegistrationOrder());
                }
                updatedConfig.setMaxAmount(maxAmount);
                updatedConfig.setUpdatedAt(now);
                updatedConfig.setActive(true);
            } else {
                updatedConfig = new AutoBidConfig(auctionId, bidderId, maxAmount,
                        autoBidRepository.nextRegistrationOrder(), now);
            }

            List<AutoBidConfig> activeConfigs = new ArrayList<>();
            for (AutoBidConfig existing : autoBidRepository.findActiveByAuctionId(auctionId)) {
                if (!bidderId.equals(existing.getBidderId())) {
                    activeConfigs.add(existing);
                }
            }
            activeConfigs.add(updatedConfig);

            ProxyBidEngine.ResolutionResult resolution = proxyBidEngine.resolveAutoBidConfiguration(
                    auction, updatedConfig, activeConfigs, now, requestId);

            Auction snapshotBefore = auction.copy();
            List<String> savedBidIds = new ArrayList<>();
            List<Bid> persistedBids = new ArrayList<>();

            try {
                AutoBidConfig savedConfig = autoBidRepository.save(updatedConfig);
                for (Bid candidate : resolution.publicBidsToRecord()) {
                    Bid saved = bidRepository.save(candidate);
                    persistedBids.add(saved);
                    savedBidIds.add(saved.getId());
                }

                boolean priceOrLeaderChanged = !persistedBids.isEmpty();
                boolean extended = false;
                AuctionUpdate update = null;
                if (priceOrLeaderChanged) {
                    if (antiSnipingPolicy.shouldExtend(now, auction.getEndTime())) {
                        auction.setEndTime(antiSnipingPolicy.computeExtendedEndTime(auction.getEndTime()));
                        auction.incrementExtensionCount();
                        extended = true;
                    }
                    auction.setCurrentPrice(resolution.newCurrentPrice());
                    auction.setLeadingBidderId(resolution.newLeadingBidderId());
                    auctionRepository.save(auction);
                    update = new AuctionUpdate(
                            auction.getId(), auction.getCurrentPrice(), auction.getLeadingBidderId(),
                            auction.getStatus(), now, auction.getEndTime(), extended,
                            auction.getExtensionCount(), true);
                }

                return new AutoBidOutcome(
                        savedConfig,
                        List.copyOf(persistedBids),
                        auction.copy(),
                        update,
                        extended,
                        priceOrLeaderChanged
                );
            } catch (RuntimeException persistenceFailure) {
                rollbackFailedMutation(auction, snapshotBefore, savedBidIds, existingOpt, auctionId, bidderId);
                throw persistenceFailure;
            }
        });

        if (outcome.event() != null) {
            eventPublisher.publish(outcome.event());
        }
        return outcome;
    }

    public void cancelAutoBid(String auctionId, String bidderId) {
        if (auctionId == null || auctionId.isBlank()) {
            throw new ValidationException("auctionId không được để trống");
        }
        if (bidderId == null || bidderId.isBlank()) {
            throw new ValidationException("bidderId không được để trống");
        }
        lockManager.runWithLock(auctionId, () -> {
            auctionRepository.findById(auctionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiên đấu giá: " + auctionId));
            AutoBidConfig existing = autoBidRepository.findByAuctionAndBidder(auctionId, bidderId)
                    .filter(AutoBidConfig::isActive)
                    .orElseThrow(() -> new ResourceNotFoundException("Không có cấu hình đấu giá tự động đang hoạt động"));
            AutoBidConfig deactivated = existing.copy();
            deactivated.setActive(false);
            deactivated.setUpdatedAt(clock.instant());
            autoBidRepository.save(deactivated);
        });
    }

    public Optional<AutoBidConfig> getAutoBidForBidder(String auctionId, String bidderId) {
        if (auctionId == null || auctionId.isBlank() || bidderId == null || bidderId.isBlank()) {
            throw new ValidationException("Thông tin phiên đấu giá và người dùng là bắt buộc");
        }
        return autoBidRepository.findByAuctionAndBidder(auctionId, bidderId)
                .filter(AutoBidConfig::isActive);
    }

    public List<AutoBidConfig> getActiveAutoBidsByBidder(String bidderId) {
        if (bidderId == null || bidderId.isBlank()) {
            throw new ValidationException("bidderId không được để trống");
        }
        return List.copyOf(autoBidRepository.findByBidderId(bidderId));
    }

    public List<Bid> getBidHistory(String auctionId) {
        if (auctionId == null || auctionId.isBlank()) {
            throw new ValidationException("auctionId không được để trống");
        }
        return List.copyOf(bidRepository.findByAuctionId(auctionId));
    }

    public AuctionLockManager getLockManager() {
        return lockManager;
    }

    public AntiSnipingPolicy getAntiSnipingPolicy() {
        return antiSnipingPolicy;
    }

    public ProxyBidEngine getProxyBidEngine() {
        return proxyBidEngine;
    }

    private void rollbackFailedMutation(Auction auction, Auction snapshotBefore,
                                        List<String> savedBidIds,
                                        Optional<AutoBidConfig> previousAutoBid,
                                        String auctionId, String bidderId) {
        auction.restoreFrom(snapshotBefore);
        if (!savedBidIds.isEmpty()) {
            try {
                bidRepository.deleteByIds(auctionId, savedBidIds);
            } catch (RuntimeException ignored) {
                // Best-effort rollback when underlying storage is unavailable.
            }
        }
        try {
            if (previousAutoBid.isPresent()) {
                autoBidRepository.save(previousAutoBid.get());
            } else {
                autoBidRepository.delete(auctionId, bidderId);
            }
        } catch (RuntimeException ignored) {
            // Best-effort rollback.
        }
    }

    private static String buildIdempotencyKey(String auctionId, String bidderId, String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        return auctionId + ":" + bidderId + ":" + requestId.trim();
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
}
