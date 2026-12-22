package com.cashflow.controller;

import com.cashflow.dto.PosCheckoutRequest;
import com.cashflow.dto.QrisConfig;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.MidtransService;
import com.cashflow.service.PosService;
import com.cashflow.service.QrisPaymentSessionService;
import com.cashflow.service.QrisService;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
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
    private final QrisService qrisService;
    private final QrisPaymentSessionService qrisSessionService;
    private final MidtransService midtransService;

    public CashierController(ProductRepository productRepository,
                             CategoryRepository categoryRepository,
                             CustomerRepository customerRepository,
                             CashAccountRepository cashAccountRepository,
                             BusinessSettingRepository settingRepository,
                             PosService posService,
                             QrisService qrisService,
                             QrisPaymentSessionService qrisSessionService,
                             MidtransService midtransService) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.customerRepository = customerRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.settingRepository = settingRepository;
        this.posService = posService;
        this.qrisService = qrisService;
        this.qrisSessionService = qrisSessionService;
        this.midtransService = midtransService;
    }

    @GetMapping
    public String index(Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        BusinessSetting setting = settingRepository.findByBusinessId(bizId).orElse(null);
        QrisConfig qris = qrisService.readConfig(bizId);
        model.addAttribute("products", productRepository.findActiveByBusinessIdWithCategory(bizId));
        model.addAttribute("categories", categoryRepository.findByBusinessIdOrderByNameAsc(bizId));
        model.addAttribute("customers", customerRepository.findByBusinessIdOrderByNameAsc(bizId));
        model.addAttribute("cashAccounts", cashAccountRepository.findByBusinessIdAndIsActiveTrueOrderByNameAsc(bizId));
        model.addAttribute("taxEnabled", setting != null && Boolean.TRUE.equals(setting.getTaxEnabled()));
        model.addAttribute("taxRate", setting != null && setting.getTaxRate() != null ? setting.getTaxRate() : BigDecimal.ZERO);
        model.addAttribute("qris", qris);
        model.addAttribute("midtransEnabled", midtransService.isConfigured());
        model.addAttribute("midtransClientKey", midtransService.getProperties().getClientKey());
        model.addAttribute("midtransSnapJsUrl", midtransService.getProperties().getSnapJsUrl());
        model.addAttribute("midtransProduction", midtransService.getProperties().isProduction());
        return "cashier/index";
    }

    /**
     * Preview QRIS dinamis (nominal otomatis terisi saat discan) + membuat sesi pending
     * untuk deteksi otomatis pembayaran masuk via webhook.
     */
    @PostMapping("/qris-preview")
    @ResponseBody
    public ResponseEntity<?> qrisPreview(@RequestBody PosCheckoutRequest request) {
        try {
            Long bizId = SecurityUtil.currentBusinessId();
            Long userId = SecurityUtil.currentUserId();
            BigDecimal total = posService.calculateTotalForPreview(bizId, request);
            QrisConfig config = qrisService.readConfig(bizId);

            String dynamicQris = null;
            String warning = null;
            if (config.hasStaticQris()) {
                try {
                    dynamicQris = qrisService.toDynamic(config.getStaticQris(), total);
                } catch (IllegalArgumentException ex) {
                    warning = "String QRIS statis tidak valid: " + ex.getMessage();
                }
            }

            QrisPaymentSessionService.QrisSession session =
                    qrisSessionService.createSession(bizId, userId, total, request);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("sessionToken", session.token);
            result.put("total", total);
            result.put("dynamicQris", dynamicQris);
            result.put("qrImageFallback", config.getImagePath());
            result.put("ewalletName", config.getEwalletName());
            result.put("ewalletNumber", config.getEwalletNumber());
            result.put("ewalletOwner", config.getEwalletOwner());
            result.put("defaultCashAccountId", config.getCashAccountId());
            if (warning != null) {
                result.put("warning", warning);
            }
            return ResponseEntity.ok(result);
        } catch (BusinessException | IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Gagal menyiapkan QRIS: " + ex.getMessage()));
        }
    }

    @GetMapping("/qris-status/{token}")
    @ResponseBody
    public ResponseEntity<?> qrisStatus(@PathVariable String token) {
        QrisPaymentSessionService.QrisSession session =
                qrisSessionService.getSession(token, SecurityUtil.currentBusinessId());
        if (session == null) {
            return ResponseEntity.ok(Map.of("status", "EXPIRED"));
        }
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("status", session.status);
        if ("PAID".equals(session.status) && session.saleResult != null) {
            res.put("sale", session.saleResult);
        }
        return ResponseEntity.ok(res);
    }

    @PostMapping("/qris-cancel/{token}")
    @ResponseBody
    public ResponseEntity<?> qrisCancel(@PathVariable String token) {
        qrisSessionService.cancelSession(token, SecurityUtil.currentBusinessId());
        return ResponseEntity.ok(Map.of("ok", true));
    }

    /**
     * Membuat transaksi Midtrans Snap untuk keranjang kasir saat ini.
     */
    @PostMapping("/midtrans/snap-token")
    @ResponseBody
    public ResponseEntity<?> midtransSnapToken(
            @RequestParam(required = false) String channel,
            @RequestBody PosCheckoutRequest request) {
        try {
            Map<String, Object> result = midtransService.createSnapTransaction(
                    SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), request, channel);
            return ResponseEntity.ok(result);
        } catch (BusinessException | IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Gagal membuat transaksi Midtrans: " + ex.getMessage()));
        }
    }

    /**
     * Memeriksa & menyinkronkan status transaksi Midtrans langsung dari server Midtrans.
     * Jika sudah lunas (settlement/capture), checkout POS otomatis diselesaikan secara idempoten.
     */
    @GetMapping("/midtrans/status/{orderId}")
    @ResponseBody
    public ResponseEntity<?> midtransStatus(@PathVariable String orderId) {
        try {
            Map<String, Object> result = midtransService.checkAndSyncStatus(
                    orderId, SecurityUtil.currentBusinessId());
            return ResponseEntity.ok(result);
        } catch (BusinessException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Gagal memeriksa status Midtrans: " + ex.getMessage()));
        }
    }

    @PostMapping("/midtrans/cancel/{orderId}")
    @ResponseBody
    public ResponseEntity<?> midtransCancel(@PathVariable String orderId) {
        midtransService.cancelLocalSession(orderId, SecurityUtil.currentBusinessId());
        return ResponseEntity.ok(Map.of("ok", true));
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
