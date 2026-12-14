package com.cashflow.service;

import com.cashflow.dto.RegisterRequest;
import com.cashflow.entity.*;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class AuthService {

    private final BusinessRepository businessRepository;
    private final BusinessSettingRepository businessSettingRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final CashAccountRepository cashAccountRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final ActivityLogService activityLogService;

    public AuthService(BusinessRepository businessRepository,
                       BusinessSettingRepository businessSettingRepository,
                       RoleRepository roleRepository,
                       UserRepository userRepository,
                       CashAccountRepository cashAccountRepository,
                       ExpenseCategoryRepository expenseCategoryRepository,
                       PasswordEncoder passwordEncoder,
                       ActivityLogService activityLogService) {
        this.businessRepository = businessRepository;
        this.businessSettingRepository = businessSettingRepository;
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.expenseCategoryRepository = expenseCategoryRepository;
        this.passwordEncoder = passwordEncoder;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public User registerOwner(RegisterRequest req) {
        String username = req.getUsername().trim().toLowerCase();
        String email = (req.getEmail() != null && !req.getEmail().isBlank()) ? req.getEmail().trim().toLowerCase() : null;

        if (!req.getPassword().equals(req.getConfirmPassword())) {
            throw new BusinessException("Konfirmasi password tidak cocok.");
        }
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new BusinessException("Username sudah digunakan. Silakan pilih username lain.");
        }
        if (email != null && userRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessException("Email sudah terdaftar. Silakan gunakan email lain.");
        }

        Role ownerRole = roleRepository.findByName("OWNER")
                .orElseThrow(() -> new BusinessException("Role OWNER belum tersedia di database."));

        // 1. Buat bisnis baru
        Business business = new Business();
        business.setName(req.getBusinessName().trim());
        business.setPhone(req.getPhone() != null ? req.getPhone().trim() : null);
        business = businessRepository.save(business);

        // 2. Pengaturan default usaha
        BusinessSetting setting = new BusinessSetting();
        setting.setBusiness(business);
        setting.setCurrency("IDR");
        setting.setTimezone("Asia/Jakarta");
        setting.setTaxEnabled(false);
        setting.setTaxRate(BigDecimal.ZERO);
        setting.setReceiptFooter("Terima kasih telah berbelanja!");
        setting.setSettings("{}");
        businessSettingRepository.save(setting);

        // 3. Akun kas default agar POS & Keuangan langsung siap dipakai
        CashAccount mainCash = new CashAccount();
        mainCash.setBusiness(business);
        mainCash.setName("Kas Utama");
        mainCash.setAccountType("CASH");
        mainCash.setOpeningBalance(BigDecimal.ZERO);
        mainCash.setIsActive(true);
        cashAccountRepository.save(mainCash);

        // 4. Kategori pengeluaran default
        for (String catName : List.of("Operasional", "Listrik & Air", "Sewa Tempat", "Gaji Karyawan", "Lainnya")) {
            ExpenseCategory ec = new ExpenseCategory();
            ec.setBusiness(business);
            ec.setName(catName);
            expenseCategoryRepository.save(ec);
        }

        // 5. Buat akun Owner
        User user = new User();
        user.setBusiness(business);
        user.setRole(ownerRole);
        user.setName(req.getName().trim());
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setIsActive(true);
        user = userRepository.save(user);

        activityLogService.log(business.getId(), user.getId(), "REGISTER",
                "Pendaftaran usaha baru: " + business.getName());
        return user;
    }

    @Transactional
    public void changePassword(Long businessId, Long userId, String currentPassword,
                               String newPassword, String confirmPassword) {
        if (currentPassword == null || currentPassword.isBlank()) {
            throw new BusinessException("Password lama wajib diisi.");
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new BusinessException("Password baru minimal 6 karakter.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new BusinessException("Konfirmasi password baru tidak cocok.");
        }
        if (newPassword.equals(currentPassword)) {
            throw new BusinessException("Password baru tidak boleh sama dengan password lama.");
        }

        User user = userRepository.findByIdAndBusinessId(userId, businessId)
                .orElseThrow(() -> new BusinessException("Pengguna tidak ditemukan."));
        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new BusinessException("Password lama tidak sesuai.");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        activityLogService.log(businessId, userId, "CHANGE_PASSWORD",
                "Pengguna " + user.getUsername() + " mengganti password sendiri");
    }
}
