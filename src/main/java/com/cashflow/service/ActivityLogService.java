package com.cashflow.service;

import com.cashflow.entity.ActivityLog;
import com.cashflow.entity.Business;
import com.cashflow.entity.User;
import com.cashflow.repository.ActivityLogRepository;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActivityLogService {

    private final ActivityLogRepository activityLogRepository;
    private final BusinessRepository businessRepository;
    private final UserRepository userRepository;

    public ActivityLogService(ActivityLogRepository activityLogRepository,
                              BusinessRepository businessRepository,
                              UserRepository userRepository) {
        this.activityLogRepository = activityLogRepository;
        this.businessRepository = businessRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public void log(Long businessId, Long userId, String action, String description) {
        ActivityLog log = new ActivityLog();
        Business business = businessRepository.getReferenceById(businessId);
        log.setBusiness(business);
        if (userId != null) {
            User user = userRepository.getReferenceById(userId);
            log.setUser(user);
        }
        log.setAction(action);
        log.setDescription(description);
        activityLogRepository.save(log);
    }
}
