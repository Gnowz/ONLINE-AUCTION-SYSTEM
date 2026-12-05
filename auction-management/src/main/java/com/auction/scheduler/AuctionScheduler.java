package com.auction.scheduler;

import com.auction.model.AuctionStatus;
import com.auction.repository.AuctionRepository;
import com.auction.service.AuctionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** Tu dong bat dau phien den gio va dong phien het gio. */
@Component
public class AuctionScheduler {

    private static final Logger log = LoggerFactory.getLogger(AuctionScheduler.class);

    private final AuctionRepository auctionRepo;
    private final AuctionService auctionService;

    public AuctionScheduler(AuctionRepository auctionRepo, AuctionService auctionService) {
        this.auctionRepo = auctionRepo;
        this.auctionService = auctionService;
    }

    @Scheduled(fixedDelayString = "${auction.scheduler.delay-ms:1000}")
    public void tick() {
        LocalDateTime now = LocalDateTime.now();

        for (Long id : auctionRepo.findIdsToActivate(AuctionStatus.SCHEDULED, now)) {
            try {
                if (auctionService.activateIfDue(id)) log.info("Auction {} -> ACTIVE", id);
            } catch (Exception e) {
                log.error("Loi khi kich hoat phien {}", id, e);
            }
        }

        for (Long id : auctionRepo.findIdsToClose(AuctionStatus.ACTIVE, now)) {
            try {
                if (auctionService.closeIfExpired(id)) log.info("Auction {} -> CLOSED", id);
            } catch (Exception e) {
                log.error("Loi khi dong phien {}", id, e);
            }
        }
    }
}
