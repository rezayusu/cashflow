package com.cashflow.controller;

import com.cashflow.dto.PosCheckoutRequest;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.PosService;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

@Controller
@RequestMapping("/cashier")
public class CashierController {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final CustomerRepository customerRepository;
    private final CashAccountRepository cashAccountRepository;
    private final BusinessSettingRepository settingRepository;
    private final PosService posService;

    public CashierController(ProductRepository productRepository,
                             CategoryRepository categoryRepository,
                             CustomerRepository customerRepository,
                             CashAccountRepository cashAccountRepository,
                             BusinessSettingRepository settingRepository,
                             PosService posService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.customerRepository = customerRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.settingRepository = settingRepository;
        this.posService = posService;
    }

    @GetMapping
    public String index(Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        BusinessSetting setting = settingRepository.findByBusinessId(bizId).orElse(null);
        model.addAttribute("products", productRepository.findActiveByBusinessIdWithCategory(bizId));
        model.addAttribute("categories", categoryRepository.findByBusinessIdOrderByNameAsc(bizId));
        model.addAttribute("customers", customerRepository.findByBusinessIdOrderByNameAsc(bizId));
        model.addAttribute("cashAccounts", cashAccountRepository.findByBusinessIdAndIsActiveTrueOrderByNameAsc(bizId));
        model.addAttribute("taxEnabled", setting != null && Boolean.TRUE.equals(setting.getTaxEnabled()));
        model.addAttribute("taxRate", setting != null && setting.getTaxRate() != null ? setting.getTaxRate() : BigDecimal.ZERO);
        return "cashier/index";
    }

    @PostMapping("/checkout")
    @ResponseBody
    public ResponseEntity<?> checkout(@RequestBody PosCheckoutRequest request) {
        try {
            Map<String, Object> result = posService.checkout(
                    SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), request);
            return ResponseEntity.ok(result);
        } catch (BusinessException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Gagal memproses transaksi: " + ex.getMessage()));
        }
    }
}
