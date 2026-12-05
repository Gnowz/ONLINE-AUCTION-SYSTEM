package com.auction;

import com.auction.dto.CreateAuctionRequest;
import com.auction.dto.PlaceBidRequest;
import com.auction.dto.WinnerResponse;
import com.auction.exception.BusinessException;
import com.auction.model.Auction;
import com.auction.model.AuctionStatus;
import com.auction.model.Product;
import com.auction.repository.AuctionRepository;
import com.auction.repository.ProductRepository;
import com.auction.service.AuctionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "auction.scheduler.delay-ms=3600000") // tat scheduler trong test
@Transactional
class AuctionServiceTest {

    @Autowired AuctionService service;
    @Autowired ProductRepository productRepo;
    @Autowired AuctionRepository auctionRepo;

    private Auction newActiveAuction() {
        Product p = productRepo.save(new Product("Dong ho", "Dong ho co"));
        return service.createAuction(new CreateAuctionRequest(
                p.getId(), bd("100"), bd("10"),
                LocalDateTime.now().minusMinutes(1), LocalDateTime.now().plusHours(1)));
    }

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test
    void futureStartIsScheduled_pastStartIsActive() {
        Product p = productRepo.save(new Product("Tranh", "x"));
        Auction a = service.createAuction(new CreateAuctionRequest(
                p.getId(), bd("50"), bd("5"),
                LocalDateTime.now().plusHours(1), LocalDateTime.now().plusHours(2)));
        assertEquals(AuctionStatus.SCHEDULED, a.getStatus());

        assertEquals(AuctionStatus.ACTIVE, newActiveAuction().getStatus());
    }

    @Test
    void endBeforeStart_isRejected() {
        Product p = productRepo.save(new Product("Xe", "x"));
        assertThrows(BusinessException.class, () -> service.createAuction(new CreateAuctionRequest(
                p.getId(), bd("1"), bd("1"),
                LocalDateTime.now().plusHours(2), LocalDateTime.now().plusHours(1))));
    }

    @Test
    void sameProductCannotHaveTwoOpenAuctions() {
        Auction a = newActiveAuction();
        assertThrows(BusinessException.class, () -> service.createAuction(new CreateAuctionRequest(
                a.getProduct().getId(), bd("1"), bd("1"),
                LocalDateTime.now().plusHours(1), LocalDateTime.now().plusHours(2))));
    }

    @Test
    void bidMustRespectStartingPriceAndIncrement() {
        Auction a = newActiveAuction();
        assertThrows(BusinessException.class, () -> service.placeBid(a.getId(), new PlaceBidRequest(1L, bd("99"))));
        service.placeBid(a.getId(), new PlaceBidRequest(1L, bd("100")));
        assertThrows(BusinessException.class, () -> service.placeBid(a.getId(), new PlaceBidRequest(2L, bd("105"))));
        service.placeBid(a.getId(), new PlaceBidRequest(2L, bd("110")));
    }

    @Test
    void autoCloseDeterminesWinner() {
        Auction a = newActiveAuction();
        service.placeBid(a.getId(), new PlaceBidRequest(1L, bd("100")));
        service.placeBid(a.getId(), new PlaceBidRequest(2L, bd("120")));

        // gia lap het gio
        a.setEndTime(LocalDateTime.now().minusSeconds(1));
        auctionRepo.saveAndFlush(a);

        assertTrue(service.closeIfExpired(a.getId()));

        Auction closed = service.getAuction(a.getId());
        assertEquals(AuctionStatus.CLOSED, closed.getStatus());
        WinnerResponse w = service.getWinner(a.getId());
        assertTrue(w.hasWinner());
        assertEquals(2L, w.winnerId());
        assertEquals(0, bd("120").compareTo(w.winningPrice()));
    }

    @Test
    void closedWithoutBidsHasNoWinner() {
        Auction a = newActiveAuction();
        service.closeNow(a.getId());
        assertFalse(service.getWinner(a.getId()).hasWinner());
    }

    @Test
    void cannotBidAfterClosed() {
        Auction a = newActiveAuction();
        service.closeNow(a.getId());
        assertThrows(BusinessException.class, () -> service.placeBid(a.getId(), new PlaceBidRequest(1L, bd("100"))));
    }
}
