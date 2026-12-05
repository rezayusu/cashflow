package com.cashflow.repository;

import com.cashflow.entity.StockMovement;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    @Query("SELECT sm FROM StockMovement sm JOIN FETCH sm.product LEFT JOIN FETCH sm.user WHERE sm.business.id = :businessId ORDER BY sm.createdAt DESC")
    List<StockMovement> findRecentByBusinessId(@Param("businessId") Long businessId, Pageable pageable);
}
