package com.cashflow.controller;

import com.cashflow.dto.RegisterRequest;
import com.cashflow.exception.BusinessException;
import com.cashflow.service.AuthService;
import com.cashflow.service.EmailService;
import jakarta.validation.Valid;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class RegisterController {

    private final AuthService authService;

    public RegisterController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/register")
    public String registerForm(Model model) {
        if (isLoggedIn()) {
            return "redirect:/dashboard";
        }
        model.addAttribute("registerRequest", new RegisterRequest());
        return "auth/register";
    }

    @PostMapping("/register")
    public String registerSubmit(@Valid @ModelAttribute("registerRequest") RegisterRequest req,
                                 BindingResult result,
                                 Model model,
                                 RedirectAttributes ra) {
        if (result.hasErrors()) {
            return "auth/register";
        }
        try {
            AuthService.RegistrationOutcome outcome = authService.registerOwner(req);
            if (outcome.verificationRequired()) {
                EmailService.DeliveryResult mail = outcome.emailResult();
                if (mail != null && mail.status() == EmailService.Status.NOT_CONFIGURED) {
                    ra.addFlashAttribute("warningMessage",
                            "Akun berhasil dibuat dengan status belum terverifikasi, namun server SMTP belum dikonfigurasi sehingga email verifikasi belum dapat dikirim. Atur MAIL_HOST pada environment variable untuk mengaktifkan pengiriman email.");
                } else if (mail != null && mail.status() == EmailService.Status.FAILED) {
                    ra.addFlashAttribute("warningMessage",
                            "Akun berhasil dibuat, namun gagal mengirim email verifikasi. Silakan coba kirim ulang verifikasi.");
                } else {
                    ra.addFlashAttribute("successMessage",
                            "Akun berhasil dibuat! Silakan cek inbox email Anda untuk memverifikasi akun sebelum login.");
                }
                return "redirect:/verify-email?pending";
            }
            return "redirect:/login?registered";
        } catch (BusinessException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            return "auth/register";
        }
    }

    private boolean isLoggedIn() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
    }
}
