package com.cashflow.controller;

import com.cashflow.exception.BusinessException;
import com.cashflow.service.AuthService;
import com.cashflow.service.EmailService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Controller untuk alur verifikasi email, kirim ulang verifikasi,
 * forgot password, reset password, dan konfirmasi perubahan email.
 */
@Controller
public class AuthFlowController {

    private final AuthService authService;

    public AuthFlowController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/verify-email")
    public String verifyEmail(@RequestParam(required = false) String token,
                              @RequestParam(required = false) String pending,
                              Model model) {
        if (token != null && !token.isBlank()) {
            try {
                authService.verifyEmail(token);
                model.addAttribute("verified", true);
                model.addAttribute("successMessage", "Email Anda berhasil diverifikasi! Akun kini aktif dan siap digunakan untuk masuk.");
            } catch (BusinessException ex) {
                model.addAttribute("verified", false);
                model.addAttribute("errorMessage", ex.getMessage());
            }
        } else {
            model.addAttribute("pending", true);
        }
        return "auth/verify-email";
    }

    @GetMapping("/resend-verification")
    public String resendVerificationPage() {
        return "redirect:/verify-email?pending";
    }

    @PostMapping("/resend-verification")
    public String resendVerificationSubmit(@RequestParam String email,
                                           HttpServletRequest request,
                                           RedirectAttributes ra) {
        try {
            EmailService.DeliveryResult res = authService.resendVerificationEmail(email, request.getRemoteAddr());
            if (res.status() == EmailService.Status.NOT_CONFIGURED) {
                ra.addFlashAttribute("warningMessage", res.message());
            } else if (res.status() == EmailService.Status.FAILED) {
                ra.addFlashAttribute("errorMessage", res.message());
            } else {
                ra.addFlashAttribute("successMessage",
                        "Jika email terdaftar dan belum terverifikasi, tautan verifikasi baru telah dikirim.");
            }
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/verify-email?pending";
    }

    @GetMapping("/forgot-password")
    public String forgotPasswordForm() {
        return "auth/forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgotPasswordSubmit(@RequestParam String email,
                                       HttpServletRequest request,
                                       RedirectAttributes ra) {
        try {
            EmailService.DeliveryResult res = authService.requestPasswordReset(email, request.getRemoteAddr());
            if (res.status() == EmailService.Status.NOT_CONFIGURED) {
                ra.addFlashAttribute("warningMessage", res.message());
            } else if (res.status() == EmailService.Status.FAILED) {
                ra.addFlashAttribute("errorMessage", res.message());
            } else {
                ra.addFlashAttribute("successMessage",
                        "Jika email terdaftar di CASHFLOW, tautan untuk mengatur ulang password telah dikirim.");
            }
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetPasswordForm(@RequestParam(required = false) String token, Model model) {
        if (token == null || token.isBlank()) {
            model.addAttribute("tokenInvalid", true);
            model.addAttribute("errorMessage", "Tautan reset password tidak valid.");
            return "auth/reset-password";
        }
        try {
            authService.validateResetToken(token);
            model.addAttribute("token", token);
            model.addAttribute("tokenInvalid", false);
        } catch (BusinessException ex) {
            model.addAttribute("tokenInvalid", true);
            model.addAttribute("errorMessage", ex.getMessage());
        }
        return "auth/reset-password";
    }

    @PostMapping("/reset-password")
    public String resetPasswordSubmit(@RequestParam String token,
                                      @RequestParam String newPassword,
                                      @RequestParam String confirmPassword,
                                      Model model,
                                      RedirectAttributes ra) {
        try {
            authService.resetPassword(token, newPassword, confirmPassword);
            ra.addFlashAttribute("successMessage",
                    "Password berhasil diatur ulang. Seluruh sesi lama telah dicabut — silakan masuk dengan password baru.");
            return "redirect:/login";
        } catch (BusinessException ex) {
            model.addAttribute("token", token);
            model.addAttribute("tokenInvalid", false);
            model.addAttribute("errorMessage", ex.getMessage());
            return "auth/reset-password";
        }
    }

    @GetMapping("/verify-email-change")
    public String verifyEmailChange(@RequestParam(required = false) String token, Model model) {
        try {
            authService.confirmEmailChange(token);
            model.addAttribute("verified", true);
            model.addAttribute("successMessage", "Alamat email baru Anda berhasil diverifikasi dan kini aktif.");
        } catch (BusinessException ex) {
            model.addAttribute("verified", false);
            model.addAttribute("errorMessage", ex.getMessage());
        }
        return "auth/verify-email";
    }
}
