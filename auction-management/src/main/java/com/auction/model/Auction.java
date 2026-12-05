package com.auction.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "auctions")
public class Auction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal startingPrice;   // gia khoi diem

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal bidIncrement;    // buoc gia

    @Column(precision = 19, scale = 2)
    private BigDecimal currentPrice;    // gia cao nhat hien tai (null neu chua co bid)

    @Column(nullable = false)
    private LocalDateTime startTime;

    @Column(nullable = false)
    private LocalDateTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AuctionStatus status;

    private Long winnerId;                       // nguoi thang cuoc
    @Column(precision = 19, scale = 2)
    private BigDecimal winningPrice;             // gia thang cuoc
    private LocalDateTime closedAt;

    public Auction() {}

    // ---- getters / setters ----
    public Long getId() { return id; }
    public Product getProduct() { return product; }
    public void setProduct(Product product) { this.product = product; }
    public BigDecimal getStartingPrice() { return startingPrice; }
    public void setStartingPrice(BigDecimal v) { this.startingPrice = v; }
    public BigDecimal getBidIncrement() { return bidIncrement; }
    public void setBidIncrement(BigDecimal v) { this.bidIncrement = v; }
    public BigDecimal getCurrentPrice() { return currentPrice; }
    public void setCurrentPrice(BigDecimal v) { this.currentPrice = v; }
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime v) { this.startTime = v; }
    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime v) { this.endTime = v; }
    public AuctionStatus getStatus() { return status; }
    public void setStatus(AuctionStatus v) { this.status = v; }
    public Long getWinnerId() { return winnerId; }
    public void setWinnerId(Long v) { this.winnerId = v; }
    public BigDecimal getWinningPrice() { return winningPrice; }
    public void setWinningPrice(BigDecimal v) { this.winningPrice = v; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public void setClosedAt(LocalDateTime v) { this.closedAt = v; }
}
