package com.cashflow.controller;

import com.cashflow.entity.BusinessSetting;
import com.cashflow.entity.Sale;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.repository.PaymentRepository;
import com.cashflow.repository.SaleRepository;
import com.cashflow.security.CustomUserDetails;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.PosService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;


@Controller
@RequestMapping("/transactions")
public class TransactionController {

    private static final ZoneId JAKARTA = ZoneId.of("Asia/Jakarta");

    private final SaleRepository saleRepository;
    private final PaymentRepository paymentRepository;
    private final BusinessSettingRepository settingRepository;
    private final PosService posService;

    public TransactionController(SaleRepository saleRepository,
                                 PaymentRepository paymentRepository,
                                 BusinessSettingRepository settingRepository,
                                 PosService posService) {
        this.saleRepository = saleRepository;
        this.paymentRepository = paymentRepository;
        this.settingRepository = settingRepository;
        this.posService = posService;
    }

    @GetMapping
    public String index(@RequestParam(required = false) LocalDate startDate,
                        @RequestParam(required = false) LocalDate endDate,
                        @RequestParam(required = false) String q,
                        @RequestParam(defaultValue = "0") int page,
                        Model model) {
        CustomUserDetails user = SecurityUtil.currentUser();
        LocalDate end = endDate != null ? endDate : LocalDate.now(JAKARTA);
        LocalDate start = startDate != null ? startDate : end.minusDays(29);
        OffsetDateTime startDt = start.atStartOfDay(JAKARTA).toOffsetDateTime();
        OffsetDateTime endDt = end.plusDays(1).atStartOfDay(JAKARTA).toOffsetDateTime();

        String keyword = q != null ? q.trim() : "";
        String pattern = "%" + keyword.toLowerCase() + "%";
        PageRequest pageable = PageRequest.of(Math.max(page, 0), 20);

        Page<Sale> salesPage = user.isCashier()
                ? saleRepository.searchByBusinessIdAndUserId(user.getBusinessId(), user.getUserId(),
                        startDt, endDt, pattern, pageable)
                : saleRepository.searchByBusinessId(user.getBusinessId(), startDt, endDt, pattern, pageable);

        StringBuilder extra = new StringBuilder();
        extra.append("&startDate=").append(start).append("&endDate=").append(end);
        if (!keyword.isEmpty()) {
            extra.append("&q=").append(URLEncoder.encode(keyword, StandardCharsets.UTF_8));
        }

        model.addAttribute("salesPage", salesPage);
        model.addAttribute("sales", salesPage.getContent());
        model.addAttribute("startDate", start);
        model.addAttribute("endDate", end);
        model.addAttribute("q", keyword);
        model.addAttribute("extraQuery", extra.toString());
        return "transactions/index";
    }

    @GetMapping("/{id}")
    public String receipt(@PathVariable Long id, Model model, RedirectAttributes ra) {
        CustomUserDetails user = SecurityUtil.currentUser();
        Sale sale = saleRepository.findDetailByIdAndBusinessId(id, user.getBusinessId()).orElse(null);
        if (sale == null) {
            ra.addFlashAttribute("errorMessage", "Transaksi tidak ditemukan.");
            return "redirect:/transactions";
        }
        if (user.isCashier() && !sale.getUser().getId().equals(user.getUserId())) {
            ra.addFlashAttribute("errorMessage", "Anda tidak memiliki izin melihat transaksi kasir lain.");
            return "redirect:/transactions";
        }
        BusinessSetting setting = settingRepository.findByBusinessId(user.getBusinessId()).orElse(null);
        model.addAttribute("sale", sale);
        model.addAttribute("payments", paymentRepository.findBySaleIdWithAccount(sale.getId()));
        model.addAttribute("receiptFooter", setting != null && setting.getReceiptFooter() != null
                ? setting.getReceiptFooter() : "Terima kasih telah berbelanja!");
        return "cashier/receipt";
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    public String cancel(@PathVariable Long id, RedirectAttributes ra) {
        try {
            posService.cancelSale(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), id);
            ra.addFlashAttribute("successMessage", "Transaksi berhasil dibatalkan. Stok dan saldo kas telah dikembalikan.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/transactions/" + id;
    }
}
