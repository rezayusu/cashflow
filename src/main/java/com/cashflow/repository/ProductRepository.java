package com.cashflow.repository;

import com.cashflow.entity.Product;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category WHERE p.business.id = :businessId ORDER BY p.name ASC")
    List<Product> findAllByBusinessIdWithCategory(@Param("businessId") Long businessId);

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category WHERE p.business.id = :businessId AND p.isActive = true ORDER BY p.name ASC")
    List<Product> findActiveByBusinessIdWithCategory(@Param("businessId") Long businessId);

    Optional<Product> findByIdAndBusinessId(Long id, Long businessId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id AND p.business.id = :businessId")
    Optional<Product> findByIdAndBusinessIdForUpdate(@Param("id") Long id, @Param("businessId") Long businessId);

    boolean existsByBusinessIdAndSkuIgnoreCase(Long businessId, String sku);

    boolean existsByBusinessIdAndSkuIgnoreCaseAndIdNot(Long businessId, String sku, Long id);

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category WHERE p.business.id = :businessId AND p.isActive = true AND p.stock <= p.minimumStock ORDER BY p.stock ASC")
    List<Product> findLowStockProducts(@Param("businessId") Long businessId);

    long countByBusinessIdAndIsActiveTrue(Long businessId);

    @Query("SELECT COUNT(p) FROM Product p WHERE p.business.id = :businessId AND p.isActive = true AND p.stock <= p.minimumStock")
    long countLowStockByBusinessId(@Param("businessId") Long businessId);
}
