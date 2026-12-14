package com.cashflow.repository;

import com.cashflow.entity.Sale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface SaleRepository extends JpaRepository<Sale, Long> {

    @Query("SELECT s FROM Sale s LEFT JOIN FETCH s.user LEFT JOIN FETCH s.customer WHERE s.business.id = :businessId ORDER BY s.createdAt DESC")
    List<Sale> findRecentByBusinessId(@Param("businessId") Long businessId, Pageable pageable);

    @Query("SELECT s FROM Sale s LEFT JOIN FETCH s.user LEFT JOIN FETCH s.customer WHERE s.business.id = :businessId AND s.createdAt >= :start AND s.createdAt < :end ORDER BY s.createdAt DESC")
    List<Sale> findByBusinessIdAndPeriod(@Param("businessId") Long businessId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    @Query(value = "SELECT s FROM Sale s LEFT JOIN FETCH s.user u LEFT JOIN FETCH s.customer c " +
            "WHERE s.business.id = :businessId AND s.createdAt >= :start AND s.createdAt < :end " +
            "AND (LOWER(s.invoiceNumber) LIKE :pattern OR LOWER(COALESCE(c.name, '')) LIKE :pattern " +
            "OR LOWER(COALESCE(u.name, '')) LIKE :pattern) ORDER BY s.createdAt DESC",
            countQuery = "SELECT COUNT(s) FROM Sale s LEFT JOIN s.user u LEFT JOIN s.customer c " +
                    "WHERE s.business.id = :businessId AND s.createdAt >= :start AND s.createdAt < :end " +
                    "AND (LOWER(s.invoiceNumber) LIKE :pattern OR LOWER(COALESCE(c.name, '')) LIKE :pattern " +
                    "OR LOWER(COALESCE(u.name, '')) LIKE :pattern)")
    Page<Sale> searchByBusinessId(@Param("businessId") Long businessId,
                                  @Param("start") OffsetDateTime start,
                                  @Param("end") OffsetDateTime end,
                                  @Param("pattern") String pattern,
                                  Pageable pageable);

    @Query(value = "SELECT s FROM Sale s LEFT JOIN FETCH s.user u LEFT JOIN FETCH s.customer c " +
            "WHERE s.business.id = :businessId AND s.user.id = :userId " +
            "AND s.createdAt >= :start AND s.createdAt < :end " +
            "AND (LOWER(s.invoiceNumber) LIKE :pattern OR LOWER(COALESCE(c.name, '')) LIKE :pattern " +
            "OR LOWER(COALESCE(u.name, '')) LIKE :pattern) ORDER BY s.createdAt DESC",
            countQuery = "SELECT COUNT(s) FROM Sale s LEFT JOIN s.user u LEFT JOIN s.customer c " +
                    "WHERE s.business.id = :businessId AND s.user.id = :userId " +
                    "AND s.createdAt >= :start AND s.createdAt < :end " +
                    "AND (LOWER(s.invoiceNumber) LIKE :pattern OR LOWER(COALESCE(c.name, '')) LIKE :pattern " +
                    "OR LOWER(COALESCE(u.name, '')) LIKE :pattern)")
    Page<Sale> searchByBusinessIdAndUserId(@Param("businessId") Long businessId,
                                           @Param("userId") Long userId,
                                           @Param("start") OffsetDateTime start,
                                           @Param("end") OffsetDateTime end,
                                           @Param("pattern") String pattern,
                                           Pageable pageable);

    @Query("SELECT s FROM Sale s LEFT JOIN FETCH s.user LEFT JOIN FETCH s.customer WHERE s.business.id = :businessId AND s.user.id = :userId AND s.createdAt >= :start AND s.createdAt < :end ORDER BY s.createdAt DESC")
    List<Sale> findByBusinessIdAndUserIdAndPeriod(@Param("businessId") Long businessId, @Param("userId") Long userId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    @Query("SELECT s FROM Sale s LEFT JOIN FETCH s.user LEFT JOIN FETCH s.customer LEFT JOIN FETCH s.items WHERE s.id = :id AND s.business.id = :businessId")
    Optional<Sale> findDetailByIdAndBusinessId(@Param("id") Long id, @Param("businessId") Long businessId);

    Optional<Sale> findByIdAndBusinessId(Long id, Long businessId);

    @Query("SELECT COALESCE(SUM(s.total), 0) FROM Sale s WHERE s.business.id = :businessId AND s.status = 'COMPLETED' AND s.createdAt >= :start AND s.createdAt < :end")
    BigDecimal sumCompletedTotalByPeriod(@Param("businessId") Long businessId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    @Query("SELECT COUNT(s) FROM Sale s WHERE s.business.id = :businessId AND s.status = 'COMPLETED' AND s.createdAt >= :start AND s.createdAt < :end")
    long countCompletedByPeriod(@Param("businessId") Long businessId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    @Query("SELECT COALESCE(SUM(s.total), 0) FROM Sale s WHERE s.business.id = :businessId AND s.user.id = :userId AND s.status = 'COMPLETED' AND s.createdAt >= :start AND s.createdAt < :end")
    BigDecimal sumCompletedTotalByUserAndPeriod(@Param("businessId") Long businessId, @Param("userId") Long userId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    @Query("SELECT COUNT(s) FROM Sale s WHERE s.business.id = :businessId AND s.user.id = :userId AND s.status = 'COMPLETED' AND s.createdAt >= :start AND s.createdAt < :end")
    long countCompletedByUserAndPeriod(@Param("businessId") Long businessId, @Param("userId") Long userId, @Param("start") OffsetDateTime start, @Param("end") OffsetDateTime end);

    List<Sale> findByBusinessIdAndCustomerIdOrderByCreatedAtDesc(Long businessId, Long customerId);

    long countByBusinessIdAndInvoiceNumberStartingWith(Long businessId, String prefix);
}
