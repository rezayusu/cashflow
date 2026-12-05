package com.cashflow.repository;

import com.cashflow.entity.ActivityLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ActivityLogRepository extends JpaRepository<ActivityLog, Long> {

    @Query("SELECT a FROM ActivityLog a LEFT JOIN FETCH a.user WHERE a.business.id = :businessId ORDER BY a.createdAt DESC")
    List<ActivityLog> findRecentByBusinessId(@Param("businessId") Long businessId, Pageable pageable);
}
