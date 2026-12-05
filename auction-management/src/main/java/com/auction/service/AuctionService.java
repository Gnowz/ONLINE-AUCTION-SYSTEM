package com.auction.service;

import com.auction.dto.*;
import com.auction.exception.BusinessException;
import com.auction.exception.NotFoundException;
import com.auction.model.*;
import com.auction.repository.AuctionRepository;
import com.auction.repository.BidRepository;
import com.auction.repository.ProductRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
public class AuctionService {

    /** Trang thai "dang mo": mot san pham chi duoc co 1 phien o cac trang thai nay. */
    private static final Set<AuctionStatus> OPEN_STATUSES =
            EnumSet.of(AuctionStatus.SCHEDULED, AuctionStatus.ACTIVE);

    private final AuctionRepository auctionRepo;
    private final ProductRepository productRepo;
    private final BidRepository bidRepo;

    public AuctionService(AuctionRepository auctionRepo, ProductRepository productRepo, BidRepository bidRepo) {
        this.auctionRepo = auctionRepo;
        this.productRepo = productRepo;
        this.bidRepo = bidRepo;
    }

    // ===================== 1. TAO PHIEN + LIEN KET SAN PHAM =====================

    @Transactional
    public Auction createAuction(CreateAuctionRequest req) {
        Product product = productRepo.findById(req.productId())
                .orElseThrow(() -> new NotFoundException("Khong tim thay san pham id=" + req.productId()));

        validateTimes(req.startTime(), req.endTime());

        if (auctionRepo.existsByProductIdAndStatusIn(product.getId(), OPEN_STATUSES)) {
            throw new BusinessException("San pham nay dang co phien dau gia chua ket thuc");
        }

        Auction a = new Auction();
        a.setProduct(product);                         // lien ket phien - san pham
        a.setStartingPrice(req.startingPrice());       // gia khoi diem
        a.setBidIncrement(req.bidIncrement());         // buoc gia
        a.setStartTime(req.startTime());               // thoi gian bat dau
        a.setEndTime(req.endTime());                   // thoi gian ket thuc
        a.setStatus(req.startTime().isAfter(LocalDateTime.now())
                ? AuctionStatus.SCHEDULED : AuctionStatus.ACTIVE);
        return auctionRepo.save(a);
    }

    // ===================== 2. SUA THONG SO (chi khi chua bat dau) =====================

    @Transactional
    public Auction updateAuction(Long id, UpdateAuctionRequest req) {
        Auction a = auctionRepo.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Khong tim thay phien id=" + id));
        if (a.getStatus() != AuctionStatus.SCHEDULED) {
            throw new BusinessException("Chi duoc sua phien o trang thai SCHEDULED, hien tai: " + a.getStatus());
        }
        validateTimes(req.startTime(), req.endTime());

        a.setStartingPrice(req.startingPrice());
        a.setBidIncrement(req.bidIncrement());
        a.setStartTime(req.startTime());
        a.setEndTime(req.endTime());
        return a;
    }

    // ===================== 3. QUAN LY TRANG THAI =====================

    @Transactional
    public Auction cancelAuction(Long id) {
        Auction a = auctionRepo.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Khong tim thay phien id=" + id));
        if (!OPEN_STATUSES.contains(a.getStatus())) {
            throw new BusinessException("Khong the huy phien o trang thai " + a.getStatus());
        }
        a.setStatus(AuctionStatus.CANCELLED);
        a.setClosedAt(LocalDateTime.now());
        return a;
    }

    /** SCHEDULED -> ACTIVE khi den gio bat dau. Tra ve true neu co thay doi. */
    @Transactional
    public boolean activateIfDue(Long id) {
        Auction a = auctionRepo.findByIdForUpdate(id).orElse(null);
        if (a == null || a.getStatus() != AuctionStatus.SCHEDULED) return false;
        if (a.getStartTime().isAfter(LocalDateTime.now())) return false;
        a.setStatus(AuctionStatus.ACTIVE);
        return true;
    }

    /** ACTIVE -> CLOSED khi het gio. Tu dong chay boi scheduler. Tra ve true neu da dong. */
    @Transactional
    public boolean closeIfExpired(Long id) {
        Auction a = auctionRepo.findByIdForUpdate(id).orElse(null);
        if (a == null || a.getStatus() != AuctionStatus.ACTIVE) return false;
        if (a.getEndTime().isAfter(LocalDateTime.now())) return false;
        closeAndDetermineWinner(a);
        return true;
    }

    /** Dong phien thu cong (admin) - dong ngay du chua het gio. */
    @Transactional
    public Auction closeNow(Long id) {
        Auction a = auctionRepo.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Khong tim thay phien id=" + id));
        if (a.getStatus() != AuctionStatus.ACTIVE) {
            throw new BusinessException("Chi dong duoc phien ACTIVE, hien tai: " + a.getStatus());
        }
        closeAndDetermineWinner(a);
        return a;
    }

    // ===================== 4. XAC DINH NGUOI THANG CUOC =====================

    private void closeAndDetermineWinner(Auction a) {
        bidRepo.findFirstByAuctionIdOrderByAmountDescCreatedAtAsc(a.getId()).ifPresent(top -> {
            a.setWinnerId(top.getBidderId());
            a.setWinningPrice(top.getAmount());
        });
        a.setStatus(AuctionStatus.CLOSED);
        a.setClosedAt(LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public WinnerResponse getWinner(Long id) {
        Auction a = getAuction(id);
        if (a.getStatus() != AuctionStatus.CLOSED) {
            throw new BusinessException("Phien chua ket thuc (status=" + a.getStatus() + ")");
        }
        if (a.getWinnerId() == null) {
            return new WinnerResponse(a.getId(), false, null, null, "Phien ket thuc, khong co ai tra gia");
        }
        return new WinnerResponse(a.getId(), true, a.getWinnerId(), a.getWinningPrice(), "OK");
    }

    // ===================== 5. TRUY VAN =====================

    @Transactional(readOnly = true)
    public Auction getAuction(Long id) {
        return auctionRepo.findById(id)
                .orElseThrow(() -> new NotFoundException("Khong tim thay phien id=" + id));
    }

    @Transactional(readOnly = true)
    public List<Auction> list(AuctionStatus status) {
        return status == null ? auctionRepo.findAll() : auctionRepo.findByStatus(status);
    }

    // ===================== 6. DAT GIA (toi thieu, de test nguoi thang) =====================
    // Module dat gia day du do thanh vien khac phu trach; day la ban toi thieu
    // de kiem chung "buoc gia" va "xac dinh nguoi thang".

    @Transactional
    public Bid placeBid(Long auctionId, PlaceBidRequest req) {
        Auction a = auctionRepo.findByIdForUpdate(auctionId)
                .orElseThrow(() -> new NotFoundException("Khong tim thay phien id=" + auctionId));

        LocalDateTime now = LocalDateTime.now();
        if (a.getStatus() != AuctionStatus.ACTIVE || !a.getEndTime().isAfter(now)) {
            throw new BusinessException("Phien khong con nhan tra gia");
        }

        BigDecimal minBid = a.getCurrentPrice() == null
                ? a.getStartingPrice()
                : a.getCurrentPrice().add(a.getBidIncrement());
        if (req.amount().compareTo(minBid) < 0) {
            throw new BusinessException("Gia toi thieu hop le la " + minBid);
        }

        Bid bid = bidRepo.save(new Bid(a, req.bidderId(), req.amount()));
        a.setCurrentPrice(req.amount());
        return bid;
    }

    // ===================== helper =====================

    private void validateTimes(LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start)) {
            throw new BusinessException("Thoi gian ket thuc phai sau thoi gian bat dau");
        }
        if (!end.isAfter(LocalDateTime.now())) {
            throw new BusinessException("Thoi gian ket thuc phai o tuong lai");
        }
    }
}
