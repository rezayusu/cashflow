package com.cashflow.controller;

import com.cashflow.entity.Business;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.security.CustomUserDetails;
import com.cashflow.service.OnboardingService;
import com.cashflow.service.UserAvatarService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.Map;

@ControllerAdvice
public class GlobalModelAdvice {

    private static final Map<String, String> CURRENCY_SYMBOLS = Map.ofEntries(
            Map.entry("IDR", "Rp"),
            Map.entry("MYR", "RM"),
            Map.entry("SGD", "S$"),
            Map.entry("THB", "฿"),
            Map.entry("PHP", "₱"),
            Map.entry("VND", "₫"),
            Map.entry("BND", "B$"),
            Map.entry("JPY", "¥"),
            Map.entry("KRW", "₩"),
            Map.entry("CNY", "¥"),
            Map.entry("SAR", "SAR"),
            Map.entry("AED", "AED"),
            Map.entry("USD", "$"),
            Map.entry("EUR", "€"),
            Map.entry("GBP", "£"),
            Map.entry("AUD", "A$")
    );

    private final BusinessRepository businessRepository;
    private final BusinessSettingRepository settingRepository;
    private final OnboardingService onboardingService;
    private final UserAvatarService avatarService;

    public GlobalModelAdvice(BusinessRepository businessRepository,
                             BusinessSettingRepository settingRepository,
                             OnboardingService onboardingService,
                             UserAvatarService avatarService) {
        this.businessRepository = businessRepository;
        this.settingRepository = settingRepository;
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
            BusinessSetting setting = settingRepository.findByBusinessId(user.getBusinessId()).orElse(null);
            String currencyCode = (setting != null && setting.getCurrency() != null && !setting.getCurrency().isBlank())
                    ? setting.getCurrency().trim().toUpperCase() : "IDR";
            String currencySymbol = CURRENCY_SYMBOLS.getOrDefault(currencyCode, currencyCode);
            String timezone = (setting != null && setting.getTimezone() != null && !setting.getTimezone().isBlank())
                    ? setting.getTimezone().trim() : "Asia/Jakarta";

            model.addAttribute("currentBusiness", biz);
            model.addAttribute("businessName", biz != null ? biz.getName() : user.getBusinessName());
            model.addAttribute("currencyCode", currencyCode);
            model.addAttribute("currencySymbol", currencySymbol);
            model.addAttribute("businessTimezone", timezone);
            model.addAttribute("onboardingCompleted", onboardingService.isCompleted(user.getBusinessId(), user.getUserId()));
            model.addAttribute("currentUserAvatar", avatarService.getAvatarUrl(user.getBusinessId(), user.getUserId()));
        }
    }
}
