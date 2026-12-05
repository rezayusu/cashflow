package com.cashflow.repository;

import com.cashflow.entity.Purchase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PurchaseRepository extends JpaRepository<Purchase, Long> {

    @Query("SELECT p FROM Purchase p JOIN FETCH p.supplier LEFT JOIN FETCH p.user WHERE p.business.id = :businessId ORDER BY p.purchaseDate DESC, p.createdAt DESC")
    List<Purchase> findAllByBusinessIdWithDetails(@Param("businessId") Long businessId);

    @Query("SELECT p FROM Purchase p JOIN FETCH p.supplier LEFT JOIN FETCH p.user LEFT JOIN FETCH p.items pi LEFT JOIN FETCH pi.product WHERE p.id = :id AND p.business.id = :businessId")
    Optional<Purchase> findDetailByIdAndBusinessId(@Param("id") Long id, @Param("businessId") Long businessId);

    Optional<Purchase> findByIdAndBusinessId(Long id, Long businessId);

    List<Purchase> findByBusinessIdAndSupplierIdOrderByPurchaseDateDesc(Long businessId, Long supplierId);

    long countByBusinessIdAndInvoiceNumberStartingWith(Long businessId, String prefix);
}
