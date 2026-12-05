package com.cashflow.repository;

import com.cashflow.entity.CashAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CashAccountRepository extends JpaRepository<CashAccount, Long> {
    List<CashAccount> findByBusinessIdOrderByNameAsc(Long businessId);
    List<CashAccount> findByBusinessIdAndIsActiveTrueOrderByNameAsc(Long businessId);
    Optional<CashAccount> findByIdAndBusinessId(Long id, Long businessId);
}
