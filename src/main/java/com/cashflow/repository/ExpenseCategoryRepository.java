package com.cashflow.repository;

import com.cashflow.entity.ExpenseCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExpenseCategoryRepository extends JpaRepository<ExpenseCategory, Long> {
    List<ExpenseCategory> findByBusinessIdOrderByNameAsc(Long businessId);
    Optional<ExpenseCategory> findByIdAndBusinessId(Long id, Long businessId);
    boolean existsByBusinessIdAndNameIgnoreCase(Long businessId, String name);
}
