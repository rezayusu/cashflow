package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.security.CustomUserDetails;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.CashierShiftService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;

@Controller
@RequestMapping("/shifts")
public class ShiftController {

    private final CashierShiftService shiftService;

    public ShiftController(CashierShiftService shiftService) {
        this.shiftService = shiftService;
    }

    @GetMapping
    public String index(Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        model.addAttribute("activeShift", shiftService.getActiveShift(bizId));
        model.addAttribute("history", shiftService.getShiftHistory(bizId));
        return "shifts/index";
    }

    @PostMapping("/open")
    public String openShift(@RequestParam BigDecimal openingCash,
                            @RequestParam(required = false) String openNote,
                            RedirectAttributes ra) {
        try {
            CustomUserDetails user = SecurityUtil.currentUser();
            shiftService.openShift(user.getBusinessId(), user.getUserId(), user.getFullName(), openingCash, openNote);
            ra.addFlashAttribute("successMessage", "Shift kasir berhasil dibuka. Selamat bertugas!");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/shifts";
    }

    @PostMapping("/close")
    public String closeShift(@RequestParam BigDecimal actualCash,
                             @RequestParam(required = false) String closeNote,
                             RedirectAttributes ra) {
        try {
            CustomUserDetails user = SecurityUtil.currentUser();
            CashierShiftService.ShiftSummary closed = shiftService.closeShift(
                    user.getBusinessId(), user.getUserId(), user.getFullName(), actualCash, closeNote);
            if (closed.difference.compareTo(BigDecimal.ZERO) == 0) {
                ra.addFlashAttribute("successMessage", "Shift kasir berhasil ditutup. Saldo laci kas COCOK (tidak ada selisih).");
            } else {
                ra.addFlashAttribute("warningMessage", "Shift kasir ditutup dengan selisih kas tercatat pada riwayat shift.");
            }
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/shifts";
    }
}
