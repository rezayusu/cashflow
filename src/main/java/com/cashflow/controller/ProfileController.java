package com.cashflow.controller;

import com.cashflow.entity.User;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.UserRepository;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.AuthService;
import com.cashflow.service.UserAvatarService;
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

    public ProfileController(UserRepository userRepository,
                             AuthService authService,
                             UserAvatarService avatarService) {
        this.userRepository = userRepository;
        this.authService = authService;
        this.avatarService = avatarService;
    }

    @GetMapping
    public String index(Model model, RedirectAttributes ra) {
        User user = userRepository.findByIdAndBusinessId(
                        SecurityUtil.currentUserId(), SecurityUtil.currentBusinessId())
                .orElse(null);
        if (user == null) {
            ra.addFlashAttribute("errorMessage", "Data profil tidak ditemukan.");
            return "redirect:/dashboard";
        }
        model.addAttribute("profile", user);
        return "profile/index";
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
                                 RedirectAttributes ra) {
        try {
            authService.changePassword(SecurityUtil.currentBusinessId(), SecurityUtil.currentUserId(),
                    currentPassword, newPassword, confirmPassword);
            ra.addFlashAttribute("successMessage", "Password berhasil diperbarui. Gunakan password baru saat login berikutnya.");
        } catch (BusinessException ex) {
            ra.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/profile";
    }
}
