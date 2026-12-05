package com.auction.repository;

import com.auction.model.Auction;
import com.auction.model.AuctionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AuctionRepository extends JpaRepository<Auction, Long> {

    List<Auction> findByStatus(AuctionStatus status);

    boolean existsByProductIdAndStatusIn(Long productId, Collection<AuctionStatus> statuses);

    @Query("select a.id from Auction a where a.status = :status and a.startTime <= :now")
    List<Long> findIdsToActivate(@Param("status") AuctionStatus status, @Param("now") LocalDateTime now);

    @Query("select a.id from Auction a where a.status = :status and a.endTime <= :now")
    List<Long> findIdsToClose(@Param("status") AuctionStatus status, @Param("now") LocalDateTime now);

    /** Khoa dong (pessimistic) de tranh dong phien va dat gia cung luc. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Auction a where a.id = :id")
    Optional<Auction> findByIdForUpdate(@Param("id") Long id);
}
