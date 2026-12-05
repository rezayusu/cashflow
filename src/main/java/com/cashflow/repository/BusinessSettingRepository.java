package com.cashflow.repository;

import com.cashflow.entity.BusinessSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BusinessSettingRepository extends JpaRepository<BusinessSetting, Long> {
    Optional<BusinessSetting> findByBusinessId(Long businessId);
}
