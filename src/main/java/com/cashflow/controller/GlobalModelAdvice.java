package com.cashflow.controller;

import com.cashflow.entity.Business;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.entity.Product;
import com.cashflow.repository.BusinessRepository;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.repository.ProductRepository;
import com.cashflow.security.CustomUserDetails;
import com.cashflow.service.OnboardingService;
import com.cashflow.service.UserAvatarService;
import com.cashflow.util.CurrencyUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

@ControllerAdvice
public class GlobalModelAdvice {

    private final BusinessRepository businessRepository;
    private final BusinessSettingRepository settingRepository;
    private final ProductRepository productRepository;
    private final OnboardingService onboardingService;
    private final UserAvatarService avatarService;

    public GlobalModelAdvice(BusinessRepository businessRepository,
                             BusinessSettingRepository settingRepository,
                             ProductRepository productRepository,
                             OnboardingService onboardingService,
                             UserAvatarService avatarService) {
        this.businessRepository = businessRepository;
        this.settingRepository = settingRepository;
        this.productRepository = productRepository;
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
            String currencyCode = CurrencyUtil.normalizeCode(setting != null ? setting.getCurrency() : null);
            String currencySymbol = CurrencyUtil.symbolOf(currencyCode);
            String timezone = (setting != null && setting.getTimezone() != null && !setting.getTimezone().isBlank())
                    ? setting.getTimezone().trim() : "Asia/Jakarta";
            List<Product> lowStock = productRepository.findLowStockProducts(user.getBusinessId());

            model.addAttribute("currentBusiness", biz);
            model.addAttribute("businessName", biz != null ? biz.getName() : user.getBusinessName());
            model.addAttribute("currencyCode", currencyCode);
            model.addAttribute("currencySymbol", currencySymbol);
            model.addAttribute("businessTimezone", timezone);
            model.addAttribute("lowStockCount", lowStock.size());
            model.addAttribute("lowStockAlerts", lowStock.size() > 8 ? lowStock.subList(0, 8) : lowStock);
            model.addAttribute("onboardingCompleted", onboardingService.isCompleted(user.getBusinessId(), user.getUserId()));
            model.addAttribute("currentUserAvatar", avatarService.getAvatarUrl(user.getBusinessId(), user.getUserId()));
        }
    }
}
