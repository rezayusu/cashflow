package com.cashflow.controller;

import com.cashflow.security.CustomUserDetails;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.OnboardingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/onboarding")
public class OnboardingController {

    private final OnboardingService onboardingService;

    public OnboardingController(OnboardingService onboardingService) {
        this.onboardingService = onboardingService;
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        CustomUserDetails user = SecurityUtil.currentUser();
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("completed", onboardingService.isCompleted(user.getBusinessId(), user.getUserId()));
        res.put("role", user.getRoleName());
        res.put("userName", user.getFullName());
        res.put("businessName", user.getBusinessName());
        res.put("steps", onboardingService.getStepsForRole(user.getRoleName()));
        return ResponseEntity.ok(res);
    }

    @PostMapping("/complete")
    public ResponseEntity<Map<String, Object>> complete() {
        CustomUserDetails user = SecurityUtil.currentUser();
        onboardingService.setCompleted(user.getBusinessId(), user.getUserId(), true);
        return ResponseEntity.ok(Map.of("ok", true, "completed", true));
    }

    @PostMapping("/reset")
    public ResponseEntity<Map<String, Object>> reset() {
        CustomUserDetails user = SecurityUtil.currentUser();
        onboardingService.setCompleted(user.getBusinessId(), user.getUserId(), false);
        return ResponseEntity.ok(Map.of("ok", true, "completed", false));
    }
}
