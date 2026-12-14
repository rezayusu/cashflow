package com.cashflow.controller;

import com.cashflow.dto.PurchaseCreateRequest;
import com.cashflow.entity.Purchase;
import com.cashflow.entity.PurchasePayment;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.PurchaseService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

@Controller
@RequestMapping("/purchases")
public class PurchaseController {

    private final PurchaseRepository purchaseRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final CashAccountRepository cashAccountRepository;
    private final PurchasePaymentRepository purchasePaymentRepository;
    private final PurchaseService purchaseService;

    public PurchaseController(PurchaseRepository purchaseRepository,
                              SupplierRepository supplierRepository,
                              ProductRepository productRepository,
                              CashAccountRepository cashAccountRepository,
                              PurchasePaymentRepository purchasePaymentRepository,
                              PurchaseService purchaseService) {
        this.purchaseRepository = purchaseRepository;
        this.supplierRepository = supplierRepository;
        this.productRepository = productRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.purchasePaymentRepository = purchasePaymentRepository;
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

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model, RedirectAttributes ra) {
        Long bizId = SecurityUtil.currentBusinessId();
        Purchase purchase = purchaseRepository.findDetailByIdAndBusinessId(id, bizId).orElse(null);
        if (purchase == null) {
            ra.addFlashAttribute("errorMessage", "Data pembelian tidak ditemukan.");
            return "redirect:/purchases";
        }
        List<PurchasePayment> payments = purchasePaymentRepository.findByPurchaseIdWithAccount(id);
        BigDecimal paid = purchasePaymentRepository.sumPaidByPurchaseId(id);
        if (paid == null) paid = BigDecimal.ZERO;
        BigDecimal remaining = purchase.getTotal().subtract(paid);
        if (remaining.compareTo(BigDecimal.ZERO) < 0) remaining = BigDecimal.ZERO;

        model.addAttribute("purchase", purchase);
        model.addAttribute("payments", payments);
        model.addAttribute("paidAmount", paid.setScale(2, RoundingMode.HALF_UP));
        model.addAttribute("remainingAmount", remaining.setScale(2, RoundingMode.HALF_UP));
        model.addAttribute("cashAccounts", cashAccountRepository.findByBusinessIdAndIsActiveTrueOrderByNameAsc(bizId));
        model.addAttribute("today", LocalDate.now());
        return "purchases/detail";
    }

    @PostMapping("/create")
    public String create(@ModelAttribute PurchaseCreateRequest request, RedirectAttributes ra) {
        try {
            Purchase purchase = purchaseService.createPurchase(
                    SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), request);
            ra.addFlashAttribute("successMessage", "Pembelian " + purchase.getInvoiceNumber() + " berhasil dicatat.");
            return "redirect:/purchases/" + purchase.getId();
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/purchases";
        }
    }

    @PostMapping("/{id}/receive")
    public String receive(@PathVariable Long id, RedirectAttributes ra) {
        try {
            purchaseService.receivePurchase(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), id);
            ra.addFlashAttribute("successMessage", "Barang diterima dan stok berhasil ditambahkan.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/purchases/" + id;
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
        return "redirect:/purchases/" + id;
    }
}
