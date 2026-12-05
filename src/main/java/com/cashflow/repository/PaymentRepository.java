package com.cashflow.repository;

import com.cashflow.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("SELECT p FROM Payment p JOIN FETCH p.cashAccount WHERE p.sale.id = :saleId")
    List<Payment> findBySaleIdWithAccount(@Param("saleId") Long saleId);

    @Query("SELECT p.paymentMethod, COUNT(p), COALESCE(SUM(p.amount), 0) " +
           "FROM Payment p JOIN p.sale s " +
           "WHERE s.business.id = :businessId AND s.status = 'COMPLETED' AND s.createdAt >= :start AND s.createdAt < :end " +
           "GROUP BY p.paymentMethod ORDER BY SUM(p.amount) DESC")
    List<Object[]> summarizeByMethodAndPeriod(@Param("businessId") Long businessId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);
}
