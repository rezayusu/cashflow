package com.cashflow.controller;

import com.cashflow.entity.Role;
import com.cashflow.entity.User;
import com.cashflow.repository.*;
import com.cashflow.security.SecurityUtil;
import com.cashflow.service.ActivityLogService;
import com.cashflow.service.UserAvatarService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Controller
@RequestMapping("/users")
public class UserController {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final BusinessRepository businessRepository;
    private final ActivityLogRepository activityLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final ActivityLogService activityLogService;
    private final UserAvatarService avatarService;

    public UserController(UserRepository userRepository,
                          RoleRepository roleRepository,
                          BusinessRepository businessRepository,
                          ActivityLogRepository activityLogRepository,
                          PasswordEncoder passwordEncoder,
                          ActivityLogService activityLogService,
                          UserAvatarService avatarService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.businessRepository = businessRepository;
        this.activityLogRepository = activityLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.activityLogService = activityLogService;
        this.avatarService = avatarService;
    }

    @GetMapping
    public String index(@RequestParam(required = false) String q,
                        @RequestParam(defaultValue = "0") int page,
                        Model model) {
        Long bizId = SecurityUtil.currentBusinessId();
        String keyword = q != null ? q.trim() : "";
        String pattern = "%" + keyword.toLowerCase() + "%";
        Page<?> logsPage = activityLogRepository.searchByBusinessId(
                bizId, pattern, PageRequest.of(Math.max(page, 0), 20));

        StringBuilder extra = new StringBuilder();
        if (!keyword.isEmpty()) {
            extra.append("&q=").append(URLEncoder.encode(keyword, StandardCharsets.UTF_8));
        }

        model.addAttribute("users", userRepository.findByBusinessIdOrderByCreatedAtDesc(bizId));
        model.addAttribute("userAvatars", avatarService.getAllAvatars(bizId));
        model.addAttribute("roles", roleRepository.findAll());
        model.addAttribute("logsPage", logsPage);
        model.addAttribute("logs", logsPage.getContent());
        model.addAttribute("q", keyword);
        model.addAttribute("extraQuery", extra.toString());
        return "users/index";
    }

    @PostMapping("/save")
    public String save(@RequestParam(required = false) Long id,
                       @RequestParam String name,
                       @RequestParam String username,
                       @RequestParam(required = false) String email,
                       @RequestParam Long roleId,
                       @RequestParam(required = false) String password,
                       RedirectAttributes ra) {
        Long bizId = SecurityUtil.currentBusinessId();
        String cleanUser = username == null ? "" : username.trim().toLowerCase();
        String cleanEmail = (email != null && !email.isBlank()) ? email.trim().toLowerCase() : null;

        if (name == null || name.isBlank() || cleanUser.length() < 3) {
            ra.addFlashAttribute("errorMessage", "Nama dan username (minimal 3 karakter) wajib diisi.");
            return "redirect:/users";
        }
        Role role = roleRepository.findById(roleId).orElse(null);
        if (role == null) {
            ra.addFlashAttribute("errorMessage", "Role tidak valid.");
            return "redirect:/users";
        }

        if (id == null) {
            if (password == null || password.length() < 6) {
                ra.addFlashAttribute("errorMessage", "Password minimal 6 karakter untuk pengguna baru.");
                return "redirect:/users";
            }
            if (userRepository.existsByUsernameIgnoreCase(cleanUser)) {
                ra.addFlashAttribute("errorMessage", "Username sudah digunakan.");
                return "redirect:/users";
            }
            if (cleanEmail != null && userRepository.existsByEmailIgnoreCase(cleanEmail)) {
                ra.addFlashAttribute("errorMessage", "Email sudah digunakan.");
                return "redirect:/users";
            }
            User u = new User();
            u.setBusiness(businessRepository.getReferenceById(bizId));
            u.setRole(role);
            u.setName(name.trim());
            u.setUsername(cleanUser);
            u.setEmail(cleanEmail);
            u.setPassword(passwordEncoder.encode(password));
            u.setIsActive(true);
            userRepository.save(u);
            activityLogService.log(bizId, SecurityUtil.currentUserId(), "CREATE_USER",
                    "Tambah akun " + cleanUser + " (" + role.getName() + ")");
            ra.addFlashAttribute("successMessage", "Pengguna berhasil ditambahkan.");
        } else {
            User u = userRepository.findByIdAndBusinessId(id, bizId).orElse(null);
            if (u == null) {
                ra.addFlashAttribute("errorMessage", "Pengguna tidak ditemukan.");
                return "redirect:/users";
            }
            if (userRepository.existsByBusinessIdAndUsernameIgnoreCaseAndIdNot(bizId, cleanUser, id)) {
                ra.addFlashAttribute("errorMessage", "Username sudah digunakan.");
                return "redirect:/users";
            }
            u.setName(name.trim());
            u.setUsername(cleanUser);
            u.setEmail(cleanEmail);
            u.setRole(role);
            if (password != null && !password.isBlank()) {
                if (password.length() < 6) {
                    ra.addFlashAttribute("errorMessage", "Password baru minimal 6 karakter.");
                    return "redirect:/users";
                }
                u.setPassword(passwordEncoder.encode(password));
            }
            userRepository.save(u);
            activityLogService.log(bizId, SecurityUtil.currentUserId(), "UPDATE_USER",
                    "Perbarui akun " + cleanUser + " (" + role.getName() + ")");
            ra.addFlashAttribute("successMessage", "Data pengguna berhasil diperbarui.");
        }
        return "redirect:/users";
    }

    @PostMapping("/{id}/toggle")
    public String toggle(@PathVariable Long id, RedirectAttributes ra) {
        Long bizId = SecurityUtil.currentBusinessId();
        if (id.equals(SecurityUtil.currentUserId())) {
            ra.addFlashAttribute("errorMessage", "Anda tidak dapat menonaktifkan akun Anda sendiri.");
            return "redirect:/users";
        }
        User u = userRepository.findByIdAndBusinessId(id, bizId).orElse(null);
        if (u != null) {
            boolean next = !Boolean.TRUE.equals(u.getIsActive());
            u.setIsActive(next);
            userRepository.save(u);
            activityLogService.log(bizId, SecurityUtil.currentUserId(),
                    next ? "ACTIVATE_USER" : "DEACTIVATE_USER",
                    (next ? "Aktifkan" : "Nonaktifkan") + " akun " + u.getUsername());
            ra.addFlashAttribute("successMessage", "Status akun berhasil diubah.");
        }
        return "redirect:/users";
    }
}
