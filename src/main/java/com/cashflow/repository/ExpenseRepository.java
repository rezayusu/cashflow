package com.cashflow.repository;

import com.cashflow.entity.Expense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    @Query("SELECT e FROM Expense e LEFT JOIN FETCH e.category JOIN FETCH e.cashAccount LEFT JOIN FETCH e.user WHERE e.business.id = :businessId ORDER BY e.expenseDate DESC, e.createdAt DESC")
    List<Expense> findAllByBusinessIdWithDetails(@Param("businessId") Long businessId);

    @Query("SELECT e FROM Expense e LEFT JOIN FETCH e.category JOIN FETCH e.cashAccount LEFT JOIN FETCH e.user WHERE e.business.id = :businessId AND e.expenseDate >= :start AND e.expenseDate <= :end ORDER BY e.expenseDate DESC, e.createdAt DESC")
    List<Expense> findByBusinessIdAndDateRange(@Param("businessId") Long businessId, @Param("start") LocalDate start, @Param("end") LocalDate end);

    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM Expense e WHERE e.business.id = :businessId AND e.expenseDate >= :start AND e.expenseDate <= :end")
    BigDecimal sumByBusinessIdAndDateRange(@Param("businessId") Long businessId, @Param("start") LocalDate start, @Param("end") LocalDate end);
}
