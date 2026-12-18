package com.auction.auction.service;

import com.auction.common.enums.BidType;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.AutoBidConfig;
import com.auction.common.model.Bid;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Deterministic, stateless proxy-bidding resolution engine.
 *
 * <p>Proxy bidding rules enforced:
 * <ol>
 *   <li>A sole automatic bidder never exposes their maximum limit; the public bid starts
 *       at the auction's starting price (or minimum required step above a prior manual leader).</li>
 *   <li>When two or more automatic bidders compete, the highest maximum limit wins at
 *       {@code min(winnerMax, secondHighestMax + effectiveIncrement)} without step-by-step loops.</li>
 *   <li>When maximum limits are equal, the earliest valid registration ({@code registrationOrder}) wins
 *       at the tied maximum limit.</li>
 *   <li>Increasing an already-leading bidder's maximum limit without new competition creates
 *       no unnecessary public bid and keeps the current price unchanged.</li>
 *   <li>Manual bids compete seamlessly against active automatic bidders: an automatic bidder
 *       with a higher (or equal earlier-registered) ceiling counter-bids up to
 *       {@code min(autoMax, manualAmount + effectiveIncrement)}.</li>
 *   <li>All generated public bids are strictly increasing in amount so {@code DataIntegrityChecker}
 *       invariants always hold.</li>
 * </ol>
 */
public final class ProxyBidEngine {

    public record ResolutionResult(
            BigDecimal newCurrentPrice,
            String newLeadingBidderId,
            List<Bid> publicBidsToRecord,
            boolean autoBidTriggered
    ) {
        public boolean stateChanged(Auction before) {
            return !Objects.equals(before.getLeadingBidderId(), newLeadingBidderId)
                    || before.getCurrentPrice().compareTo(newCurrentPrice) != 0
                    || !publicBidsToRecord.isEmpty();
        }
    }

    public BigDecimal effectiveIncrement(BigDecimal minBidStep) {
        return (minBidStep != null && minBidStep.signum() > 0) ? minBidStep : BigDecimal.ONE;
    }

    public BigDecimal minimumNextBid(Auction auction) {
        BigDecimal current = auction.getCurrentPrice();
        if (auction.getLeadingBidderId() == null) {
            return current;
        }
        return current.add(effectiveIncrement(auction.getMinBidStep()));
    }

    public void validateManualAmount(Auction auction, BigDecimal amount) {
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

    public void validateAutoBidLimit(Auction auction, String bidderId, BigDecimal maxAmount) {
        BigDecimal current = auction.getCurrentPrice();
        String leader = auction.getLeadingBidderId();
        if (leader == null) {
            if (maxAmount.compareTo(auction.getStartingPrice()) < 0) {
                throw new InvalidBidException("Hạn mức đấu giá tự động phải từ giá khởi điểm trở lên");
            }
            return;
        }
        if (bidderId.equals(leader)) {
            if (maxAmount.compareTo(current) < 0) {
                throw new InvalidBidException("Hạn mức tối đa không được thấp hơn giá dẫn đầu hiện tại");
            }
            return;
        }
        BigDecimal requiredNext = minimumNextBid(auction);
        if (maxAmount.compareTo(requiredNext) < 0) {
            throw new InvalidBidException("Hạn mức đấu giá tự động phải đạt tối thiểu " + requiredNext.toPlainString());
        }
    }

    public ResolutionResult resolveManualBid(Auction auction, String bidderId, BigDecimal manualAmount,
                                             List<AutoBidConfig> activeAutoBids, Instant now, String requestId) {
        validateManualAmount(auction, manualAmount);

        AutoBidConfig strongestCompetitor = activeAutoBids.stream()
                .filter(AutoBidConfig::isActive)
                .filter(config -> !bidderId.equals(config.getBidderId()))
                .filter(config -> config.getMaxAmount().compareTo(auction.getCurrentPrice()) > 0)
                .min(Comparator.comparing(AutoBidConfig::getMaxAmount, Comparator.reverseOrder())
                        .thenComparingLong(AutoBidConfig::getRegistrationOrder))
                .orElse(null);

        if (strongestCompetitor == null || manualAmount.compareTo(strongestCompetitor.getMaxAmount()) > 0) {
            Bid manualBid = new Bid(auction.getId(), bidderId, manualAmount, now, BidType.MANUAL, requestId);
            return new ResolutionResult(manualAmount, bidderId, List.of(manualBid), false);
        }

        if (manualAmount.compareTo(strongestCompetitor.getMaxAmount()) == 0) {
            // Earliest registration wins equal maximum limits; record the winning proxy bid at the tied price.
            Bid proxyTieWin = new Bid(auction.getId(), strongestCompetitor.getBidderId(),
                    strongestCompetitor.getMaxAmount(), now, BidType.AUTO, requestId);
            return new ResolutionResult(strongestCompetitor.getMaxAmount(),
                    strongestCompetitor.getBidderId(), List.of(proxyTieWin), true);
        }

        // Manual bid is valid (> currentPrice) and below strongestCompetitor.maxAmount:
        // record the manual bid, followed immediately by the proxy counter-bid.
        BigDecimal step = effectiveIncrement(auction.getMinBidStep());
        BigDecimal counterPrice = manualAmount.add(step).min(strongestCompetitor.getMaxAmount());
        Bid manualBid = new Bid(auction.getId(), bidderId, manualAmount, now, BidType.MANUAL, requestId);
        Bid proxyCounter = new Bid(auction.getId(), strongestCompetitor.getBidderId(),
                counterPrice, now, BidType.AUTO, null);
        return new ResolutionResult(counterPrice, strongestCompetitor.getBidderId(),
                List.of(manualBid, proxyCounter), true);
    }

    public ResolutionResult resolveAutoBidConfiguration(Auction auction, AutoBidConfig configured,
                                                        List<AutoBidConfig> activeAutoBids,
                                                        Instant now, String requestId) {
        BigDecimal currentPrice = auction.getCurrentPrice();
        BigDecimal startingPrice = auction.getStartingPrice();
        String currentLeader = auction.getLeadingBidderId();

        Map<String, Contender> contendersByBidder = new HashMap<>();
        for (AutoBidConfig config : activeAutoBids) {
            if (!config.isActive()) {
                continue;
            }
            BigDecimal ceiling = config.getMaxAmount();
            if (config.getBidderId().equals(currentLeader) && ceiling.compareTo(currentPrice) < 0) {
                ceiling = currentPrice;
            }
            if (ceiling.compareTo(startingPrice) < 0) {
                continue;
            }
            contendersByBidder.put(config.getBidderId(),
                    new Contender(config.getBidderId(), ceiling, config.getRegistrationOrder()));
        }

        if (currentLeader != null && !contendersByBidder.containsKey(currentLeader)) {
            // Preserve the current manual leader as the baseline contender with priority order 0.
            contendersByBidder.put(currentLeader, new Contender(currentLeader, currentPrice, 0L));
        }

        List<Contender> ranked = new ArrayList<>(contendersByBidder.values());
        ranked.sort(Comparator.comparing(Contender::ceiling, Comparator.reverseOrder())
                .thenComparingLong(Contender::order));

        if (ranked.isEmpty()) {
            return new ResolutionResult(currentPrice, currentLeader, List.of(), false);
        }

        Contender winner = ranked.get(0);
        if (ranked.size() == 1) {
            if (currentLeader == null) {
                Bid openingAutoBid = new Bid(auction.getId(), winner.bidderId(),
                        startingPrice, now, BidType.AUTO, requestId);
                return new ResolutionResult(startingPrice, winner.bidderId(), List.of(openingAutoBid), true);
            }
            // Current leader raised/adjusted their own ceiling with no competing bidder.
            return new ResolutionResult(currentPrice, currentLeader, List.of(), false);
        }

        Contender runnerUp = ranked.get(1);
        BigDecimal step = effectiveIncrement(auction.getMinBidStep());
        BigDecimal computedPrice;
        if (winner.ceiling().compareTo(runnerUp.ceiling()) == 0) {
            computedPrice = winner.ceiling();
        } else {
            computedPrice = runnerUp.ceiling().add(step).min(winner.ceiling());
        }
        if (computedPrice.compareTo(currentPrice) < 0) {
            computedPrice = currentPrice;
        }

        if (winner.bidderId().equals(currentLeader) && computedPrice.compareTo(currentPrice) == 0) {
            // No public price or leader change needed.
            return new ResolutionResult(currentPrice, currentLeader, List.of(), false);
        }

        Bid winningAutoBid = new Bid(auction.getId(), winner.bidderId(),
                computedPrice, now, BidType.AUTO,
                winner.bidderId().equals(configured.getBidderId()) ? requestId : null);
        return new ResolutionResult(computedPrice, winner.bidderId(), List.of(winningAutoBid), true);
    }

    private record Contender(String bidderId, BigDecimal ceiling, long order) {
    }
}
