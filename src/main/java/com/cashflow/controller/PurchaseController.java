package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.PurchaseService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

@Controller
@RequestMapping("/purchases")
public class PurchaseController {

    private final PurchaseRepository purchaseRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final CashAccountRepository cashAccountRepository;
    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseRepository purchaseRepository,
                              SupplierRepository supplierRepository,
                              ProductRepository productRepository,
                              CashAccountRepository cashAccountRepository,
                              PurchaseService purchaseService) {
        this.purchaseRepository = purchaseRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.purchaseService = purchaseService;
    }

    @GetMapping
    public String index(Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        model.addAttribute("purchases", purchaseRepository.findAllByBusinessIdWithDetails(bizId));
        model.addAttribute("suppliers", supplierRepository.findByBusinessIdOrderByNameAsc(bizId));
        model.addAttribute("products", productRepository.findActiveByBusinessIdWithCategory(bizId));
        model.addAttribute("cashAccounts", cashAccountRepository.findByBusinessIdAndIsActiveTrueOrderByNameAsc(bizId));
        model.addAttribute("today", LocalDate.now());
        return "purchases/index";
    }

    @PostMapping("/create")
    public String create(@RequestParam Long supplierId,
                         @RequestParam(required = false) LocalDate purchaseDate,
                         @RequestParam Long productId,
                         @RequestParam BigDecimal quantity,
                         @RequestParam BigDecimal purchasePrice,
                         @RequestParam(defaultValue = "true") boolean receiveNow,
                         @RequestParam(required = false) Long cashAccountId,
                         RedirectAttributes ra) {
        try {
            purchaseService.createPurchase(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    supplierId, purchaseDate, productId, quantity, purchasePrice, receiveNow, cashAccountId);
            ra.addFlashAttribute("successMessage", "Pembelian berhasil dicatat.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/purchases";
    }

    @PostMapping("/{id}/receive")
    public String receive(@PathVariable Long id, RedirectAttributes ra) {
        try {
            purchaseService.receivePurchase(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), id);
            ra.addFlashAttribute("successMessage", "Barang diterima dan stok berhasil ditambahkan.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/purchases";
    }

    @PostMapping("/{id}/pay")
    public String pay(@PathVariable Long id,
                      @RequestParam Long cashAccountId,
                      @RequestParam BigDecimal amount,
                      RedirectAttributes ra) {
        try {
            purchaseService.recordPayment(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), id, cashAccountId, amount);
            ra.addFlashAttribute("successMessage", "Pembayaran ke supplier berhasil dicatat.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/purchases";
    }
}
