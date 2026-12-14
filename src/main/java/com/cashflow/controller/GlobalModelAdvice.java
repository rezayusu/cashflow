package com.cashflow.controller;

import com.cashflow.entity.Business;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.security.CustomUserDetails;
import com.cashflow.service.OnboardingService;
import com.cashflow.service.UserAvatarService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class GlobalModelAdvice {

    private final BusinessRepository businessRepository;
    private final OnboardingService onboardingService;
    private final UserAvatarService avatarService;

    public GlobalModelAdvice(BusinessRepository businessRepository,
                             OnboardingService onboardingService,
                             UserAvatarService avatarService) {
        this.businessRepository = businessRepository;
        this.onboardingService = onboardingService;
        this.avatarService = avatarService;
    }

    @ModelAttribute
    public void addGlobalAttributes(Model model, HttpServletRequest request) {
        model.addAttribute("currentPath", request.getRequestURI());
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails user) {
            model.addAttribute("currentUser", user);
            Business biz = businessRepository.findById(user.getBusinessId()).orElse(null);
            model.addAttribute("currentBusiness", biz);
            model.addAttribute("businessName", biz != null ? biz.getName() : user.getBusinessName());
            model.addAttribute("onboardingCompleted", onboardingService.isCompleted(user.getBusinessId(), user.getUserId()));
            model.addAttribute("currentUserAvatar", avatarService.getAvatarUrl(user.getBusinessId(), user.getUserId()));
        }
    }
}
