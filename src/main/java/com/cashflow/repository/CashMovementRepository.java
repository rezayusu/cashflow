package com.cashflow.repository;

import com.cashflow.entity.CashMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public interface CashMovementRepository extends JpaRepository<CashMovement, Long> {

    @Query("SELECT cm FROM CashMovement cm JOIN FETCH cm.cashAccount WHERE cm.business.id = :businessId ORDER BY cm.createdAt DESC")
    List<CashMovement> findByBusinessIdOrderByCreatedAtDesc(@Param("businessId") Long businessId);

    @Query(value = "SELECT cm FROM CashMovement cm JOIN FETCH cm.cashAccount a " +
            "WHERE cm.business.id = :businessId AND (LOWER(COALESCE(cm.description, '')) LIKE :pattern " +
            "OR LOWER(a.name) LIKE :pattern OR LOWER(cm.direction) LIKE :pattern) " +
            "ORDER BY cm.createdAt DESC",
            countQuery = "SELECT COUNT(cm) FROM CashMovement cm JOIN cm.cashAccount a " +
                    "WHERE cm.business.id = :businessId AND (LOWER(COALESCE(cm.description, '')) LIKE :pattern " +
                    "OR LOWER(a.name) LIKE :pattern OR LOWER(cm.direction) LIKE :pattern)")
    Page<CashMovement> searchByBusinessId(@Param("businessId") Long businessId,
                                          @Param("pattern") String pattern,
                                          Pageable pageable);

    @Query("SELECT cm FROM CashMovement cm JOIN FETCH cm.cashAccount WHERE cm.business.id = :businessId AND cm.createdAt >= :start AND cm.createdAt < :end ORDER BY cm.createdAt DESC")
    List<CashMovement> findByBusinessIdAndPeriod(@Param("businessId") Long businessId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    @Query("SELECT COALESCE(SUM(CASE WHEN cm.direction = 'IN' THEN cm.amount ELSE -cm.amount END), 0) " +
           "FROM CashMovement cm WHERE cm.business.id = :businessId AND cm.cashAccount.id = :accountId")
    BigDecimal sumNetMovementByAccount(@Param("businessId") Long businessId, @Param("accountId") Long accountId);

    @Query("SELECT COALESCE(SUM(cm.amount), 0) FROM CashMovement cm WHERE cm.business.id = :businessId AND cm.direction = :direction AND cm.createdAt >= :start AND cm.createdAt < :end")
    BigDecimal sumByDirectionAndPeriod(@Param("businessId") Long businessId, @Param("direction") String direction, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);
}
