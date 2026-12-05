package com.cashflow.repository;

import com.cashflow.entity.IncomeTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface IncomeTransactionRepository extends JpaRepository<IncomeTransaction, Long> {

    @Query("SELECT i FROM IncomeTransaction i JOIN FETCH i.cashAccount LEFT JOIN FETCH i.user WHERE i.business.id = :businessId ORDER BY i.incomeDate DESC, i.createdAt DESC")
    List<IncomeTransaction> findAllByBusinessIdWithDetails(@Param("businessId") Long businessId);

    @Query("SELECT i FROM IncomeTransaction i JOIN FETCH i.cashAccount LEFT JOIN FETCH i.user WHERE i.business.id = :businessId AND i.incomeDate >= :start AND i.incomeDate <= :end ORDER BY i.incomeDate DESC, i.createdAt DESC")
    List<IncomeTransaction> findByBusinessIdAndDateRange(@Param("businessId") Long businessId, @Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("SELECT COALESCE(SUM(i.amount), 0) FROM IncomeTransaction i WHERE i.business.id = :businessId AND i.incomeDate >= :start AND i.incomeDate <= :end")
    BigDecimal sumByBusinessIdAndDateRange(@Param("businessId") Long businessId, @Param("start") LocalDate start, @Param("end") LocalDate end);
}
