package com.cashflow.controller;

import com.cashflow.security.CustomUserDetails;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.OnboardingService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HelpController {

    private final OnboardingService onboardingService;

    public HelpController(OnboardingService onboardingService) {
        this.onboardingService = onboardingService;
    }

    @GetMapping("/help")
    public String help(Model model) {
        CustomUserDetails user = SecurityUtil.currentUser();
        model.addAttribute("roleSteps", onboardingService.getStepsForRole(user.getRoleName()));
        return "onboarding/help";
    }
}
