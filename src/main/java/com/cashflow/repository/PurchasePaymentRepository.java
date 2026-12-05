package com.cashflow.repository;

import com.cashflow.entity.PurchasePayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface PurchasePaymentRepository extends JpaRepository<PurchasePayment, Long> {

    @Query("SELECT pp FROM PurchasePayment pp JOIN FETCH pp.cashAccount WHERE pp.purchase.id = :purchaseId ORDER BY pp.paymentDate DESC")
    List<PurchasePayment> findByPurchaseIdWithAccount(@Param("purchaseId") Long purchaseId);

    @Query("SELECT COALESCE(SUM(pp.amount), 0) FROM PurchasePayment pp WHERE pp.purchase.id = :purchaseId")
    BigDecimal sumPaidByPurchaseId(@Param("purchaseId") Long purchaseId);
}
