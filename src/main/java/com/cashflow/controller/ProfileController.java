package com.cashflow.controller;

import com.cashflow.entity.User;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.UserRepository;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.AccountSecurityService;
import com.cashflow.service.AuthService;
import com.cashflow.service.EmailService;
import com.cashflow.service.UserAvatarService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/profile")
public class ProfileController {

    private final UserRepository userRepository;
    private final AuthService authService;
    private final UserAvatarService avatarService;
    private final AccountSecurityService securityService;

    public ProfileController(UserRepository userRepository,
                             AuthService authService,
                             UserAvatarService avatarService,
                             AccountSecurityService securityService) {
        this.userRepository = userRepository;
        this.authService = authService;
        this.avatarService = avatarService;
        this.securityService = securityService;
    }

    @GetMapping
    public String index(Model model, RedirectAttributes ra) {
        Long bizId = SecurityUtil.currentBusinessId();
        Long userId = SecurityUtil.currentUserId();
        User user = userRepository.findByIdAndBusinessId(userId, bizId).orElse(null);
        if (user == null) {
            ra.addFlashAttribute("errorMessage", "Data profil tidak ditemukan.");
            return "redirect:/dashboard";
        }
        AccountSecurityService.UserSecurityState sec = securityService.getUserState(bizId, userId);
        model.addAttribute("profile", user);
        model.addAttribute("securityState", sec);
        model.addAttribute("activeSessions", securityService.countActiveSessions(userId));
        return "profile/index";
    }

    @PostMapping("/update")
    public String updateProfile(@RequestParam String name, RedirectAttributes ra) {
        try {
            authService.updateProfileName(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), name);
            ra.addFlashAttribute("successMessage", "Nama profil berhasil diperbarui.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/email")
    public String requestEmailChange(@RequestParam String newEmail,
                                     HttpServletRequest request,
                                     RedirectAttributes ra) {
        try {
            EmailService.DeliveryResult res = authService.requestEmailChange(
                    SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    newEmail, request.getRemoteAddr());
            if (res.status() == EmailService.Status.NOT_CONFIGURED) {
                ra.addFlashAttribute("warningMessage",
                        "Permintaan perubahan email dicatat (menunggu verifikasi), namun SMTP belum dikonfigurasi pada server.");
            } else if (res.status() == EmailService.Status.FAILED) {
                ra.addFlashAttribute("errorMessage", res.message());
            } else {
                ra.addFlashAttribute("successMessage",
                        "Tautan verifikasi telah dikirim ke email baru Anda. Email aktif tidak berubah sebelum dikonfirmasi.");
            }
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/avatar")
    public String uploadAvatar(@RequestParam("avatarFile") MultipartFile avatarFile, RedirectAttributes ra) {
        try {
            avatarService.uploadAvatar(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(), avatarFile);
            ra.addFlashAttribute("successMessage", "Foto profil berhasil diperbarui.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/avatar/delete")
    public String deleteAvatar(RedirectAttributes ra) {
        avatarService.removeAvatar(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId());
        ra.addFlashAttribute("successMessage", "Foto profil berhasil dihapus.");
        return "redirect:/profile";
    }

    @PostMapping("/password")
    public String changePassword(@RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 @RequestParam String confirmPassword,
                                 HttpServletRequest request,
                                 RedirectAttributes ra) {
        try {
            HttpSession session = request.getSession(false);
            String currentSessionId = session != null ? session.getId() : null;
            authService.changePassword(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    currentPassword, newPassword, confirmPassword, currentSessionId);
            ra.addFlashAttribute("successMessage",
                    "Password berhasil diperbarui dan sesi di perangkat lain telah dicabut.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/logout-others")
    public String logoutOtherSessions(HttpServletRequest request, RedirectAttributes ra) {
        HttpSession session = request.getSession(false);
        String currentSessionId = session != null ? session.getId() : null;
        int revoked = securityService.revokeUserSessions(SecurityUtil.currentUserId(), currentSessionId);
        ra.addFlashAttribute("successMessage",
                revoked > 0 ? revoked + " sesi pada perangkat lain berhasil dikeluarkan." : "Tidak ada sesi aktif lain selain perangkat ini.");
        return "redirect:/profile";
    }
}
