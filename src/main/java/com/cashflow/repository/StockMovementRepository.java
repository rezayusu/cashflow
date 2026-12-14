package com.cashflow.repository;

import com.cashflow.entity.StockMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    @Query("SELECT sm FROM StockMovement sm JOIN FETCH sm.product LEFT JOIN FETCH sm.user WHERE sm.business.id = :businessId ORDER BY sm.createdAt DESC")
    List<StockMovement> findRecentByBusinessId(@Param("businessId") Long businessId, Pageable pageable);

    @Query(value = "SELECT sm FROM StockMovement sm JOIN FETCH sm.product p LEFT JOIN FETCH sm.user u " +
            "WHERE sm.business.id = :businessId AND (LOWER(p.name) LIKE :pattern OR LOWER(p.sku) LIKE :pattern " +
            "OR LOWER(COALESCE(sm.notes, '')) LIKE :pattern OR LOWER(COALESCE(u.name, '')) LIKE :pattern) " +
            "ORDER BY sm.createdAt DESC",
            countQuery = "SELECT COUNT(sm) FROM StockMovement sm JOIN sm.product p LEFT JOIN sm.user u " +
                    "WHERE sm.business.id = :businessId AND (LOWER(p.name) LIKE :pattern OR LOWER(p.sku) LIKE :pattern " +
                    "OR LOWER(COALESCE(sm.notes, '')) LIKE :pattern OR LOWER(COALESCE(u.name, '')) LIKE :pattern)")
    Page<StockMovement> searchByBusinessId(@Param("businessId") Long businessId,
                                           @Param("pattern") String pattern,
                                           Pageable pageable);
}
