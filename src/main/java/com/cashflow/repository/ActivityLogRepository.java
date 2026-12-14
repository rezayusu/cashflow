package com.cashflow.repository;

import com.cashflow.entity.ActivityLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {

    @Query("SELECT a FROM ActivityLog a LEFT JOIN FETCH a.user WHERE a.business.id = :businessId ORDER BY a.createdAt DESC")
    List<ActivityLog> findRecentByBusinessId(@Param("businessId") Long businessId, Pageable pageable);

    @Query(value = "SELECT a FROM ActivityLog a LEFT JOIN FETCH a.user u " +
            "WHERE a.business.id = :businessId AND (LOWER(a.action) LIKE :pattern " +
            "OR LOWER(COALESCE(a.description, '')) LIKE :pattern OR LOWER(COALESCE(u.name, '')) LIKE :pattern) " +
            "ORDER BY a.createdAt DESC",
            countQuery = "SELECT COUNT(a) FROM ActivityLog a LEFT JOIN a.user u " +
                    "WHERE a.business.id = :businessId AND (LOWER(a.action) LIKE :pattern " +
                    "OR LOWER(COALESCE(a.description, '')) LIKE :pattern OR LOWER(COALESCE(u.name, '')) LIKE :pattern)")
    Page<ActivityLog> searchByBusinessId(@Param("businessId") Long businessId,
                                         @Param("pattern") String pattern,
                                         Pageable pageable);
}
