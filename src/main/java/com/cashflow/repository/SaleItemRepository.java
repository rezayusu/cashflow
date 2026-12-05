package com.cashflow.repository;

import com.cashflow.entity.SaleItem;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public interface SaleItemRepository extends JpaRepository<SaleItem, Long> {

    @Query("SELECT si.productName, SUM(si.quantity), SUM(si.subtotal) " +
           "FROM SaleItem si JOIN si.sale s " +
           "WHERE s.business.id = :businessId AND s.status = 'COMPLETED' AND s.createdAt >= :start AND s.createdAt < :end " +
           "GROUP BY si.productName ORDER BY SUM(si.quantity) DESC")
    List<Object[]> findTopSellingProducts(@Param("businessId") Long businessId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end, Pageable pageable);

    @Query("SELECT COALESCE(SUM(si.costPrice * si.quantity), 0) " +
           "FROM SaleItem si JOIN si.sale s " +
           "WHERE s.business.id = :businessId AND s.status = 'COMPLETED' AND s.createdAt >= :start AND s.createdAt < :end")
    BigDecimal sumCogsByPeriod(@Param("businessId") Long businessId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);
}
