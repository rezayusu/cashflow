package com.cashflow.service;

import com.cashflow.dto.RegisterRequest;
import com.cashflow.entity.*;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

@Service
public class AuthService {

    public record RegistrationOutcome(User user, boolean verificationRequired, EmailService.DeliveryResult emailResult) {}

    private final BusinessRepository businessRepository;
    private final BusinessSettingRepository businessSettingRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final CashAccountRepository cashAccountRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final ActivityLogService activityLogService;
    private final PasswordPolicyService passwordPolicyService;
    private final AccountSecurityService accountSecurityService;
    private final EmailService emailService;
    private final LoginRateLimitService rateLimitService;
    private final boolean requireEmailVerification;

    public AuthService(BusinessRepository businessRepository,
                       BusinessSettingRepository businessSettingRepository,
                       RoleRepository roleRepository,
                       UserRepository userRepository,
                       CashAccountRepository cashAccountRepository,
                       ExpenseCategoryRepository expenseCategoryRepository,
                       PasswordEncoder passwordEncoder,
                       ActivityLogService activityLogService,
                       PasswordPolicyService passwordPolicyService,
                       AccountSecurityService accountSecurityService,
                       EmailService emailService,
                       LoginRateLimitService rateLimitService,
                       @Value("${cashflow.auth.require-email-verification:true}") boolean requireEmailVerification) {
        this.businessRepository = businessRepository;
        this.businessSettingRepository = businessSettingRepository;
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.cashAccountRepository = cashAccountRepository;
        this.expenseCategoryRepository = expenseCategoryRepository;
        this.passwordEncoder = passwordEncoder;
        this.activityLogService = activityLogService;
        this.passwordPolicyService = passwordPolicyService;
        this.accountSecurityService = accountSecurityService;
        this.emailService = emailService;
        this.rateLimitService = rateLimitService;
        this.requireEmailVerification = requireEmailVerification;
    }

    @Transactional
    public RegistrationOutcome registerOwner(RegisterRequest req) {
        String username = req.getUsername().trim().toLowerCase(Locale.ROOT);
        String email = req.getEmail() != null ? req.getEmail().trim().toLowerCase(Locale.ROOT) : "";

        if (email.isBlank()) {
            throw new BusinessException("Alamat email wajib diisi.");
        }
        if (!req.isAcceptTerms()) {
            throw new BusinessException("Anda harus menyetujui Kebijakan Privasi dan Ketentuan Penggunaan.");
        }
        if (!req.getPassword().equals(req.getConfirmPassword())) {
            throw new BusinessException("Konfirmasi password tidak cocok.");
        }
        passwordPolicyService.validate(req.getPassword(), username, email);

        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new BusinessException("Pendaftaran tidak dapat diproses. Periksa kembali username atau email Anda.");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new BusinessException("Pendaftaran tidak dapat diproses. Periksa kembali username atau email Anda.");
        }

        Role ownerRole = roleRepository.findByName("OWNER")
                .orElseThrow(() -> new BusinessException("Role OWNER belum tersedia di database."));

        // 1. Buat bisnis baru
        Business business = new Business();
        business.setName(req.getBusinessName().trim());
        business.setPhone(req.getPhone() != null && !req.getPhone().isBlank() ? req.getPhone().trim() : null);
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

        // 3. Akun kas default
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

        // 5. Buat akun Owner dengan password BCrypt(12)
        User user = new User();
        user.setBusiness(business);
        user.setRole(ownerRole);
        user.setName(req.getName().trim());
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setIsActive(true);
        user = userRepository.save(user);

        EmailService.DeliveryResult mailResult = null;
        if (requireEmailVerification) {
            accountSecurityService.markUnverified(business.getId(), user.getId());
            String token = accountSecurityService.issueToken(
                    business.getId(), user.getId(),
                    AccountSecurityService.TOKEN_EMAIL_VERIFY, email,
                    AccountSecurityService.VERIFY_TOKEN_TTL);
            mailResult = emailService.sendVerificationEmail(email, user.getName(), token);
        } else {
            accountSecurityService.markVerified(business.getId(), user.getId());
        }

        activityLogService.log(business.getId(), user.getId(), "REGISTER",
                "Pendaftaran usaha baru: " + business.getName());
        return new RegistrationOutcome(user, requireEmailVerification, mailResult);
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        AccountSecurityService.TokenValidationResult res =
                accountSecurityService.consumeToken(rawToken, AccountSecurityService.TOKEN_EMAIL_VERIFY);
        User user = userRepository.findByIdAndBusinessId(res.userId, res.businessId)
                .orElseThrow(() -> new BusinessException("Akun tidak ditemukan."));
        accountSecurityService.markVerified(res.businessId, user.getId());
        activityLogService.log(res.businessId, user.getId(), "EMAIL_VERIFIED",
                "Alamat email akun berhasil diverifikasi.");
    }

    @Transactional
    public EmailService.DeliveryResult resendVerificationEmail(String rawEmail, String clientIp) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (!rateLimitService.allowEmailAction("verify", clientIp + ":" + email)) {
            throw new BusinessException("Terlalu banyak permintaan kirim ulang. Silakan tunggu beberapa menit.");
        }
        if (!emailService.isSmtpConfigured()) {
            return new EmailService.DeliveryResult(EmailService.Status.NOT_CONFIGURED,
                    "Server SMTP belum dikonfigurasi. Email verifikasi tidak dapat dikirim.");
        }
        List<User> matches = userRepository.findByLoginWithDetails(email);
        if (!matches.isEmpty()) {
            User user = matches.get(0);
            AccountSecurityService.UserSecurityState state =
                    accountSecurityService.getUserState(user.getBusiness().getId(), user.getId());
            if (Boolean.TRUE.equals(user.getIsActive()) && !state.emailVerified && user.getEmail() != null) {
                String token = accountSecurityService.issueToken(
                        user.getBusiness().getId(), user.getId(),
                        AccountSecurityService.TOKEN_EMAIL_VERIFY, user.getEmail(),
                        AccountSecurityService.VERIFY_TOKEN_TTL);
                return emailService.sendVerificationEmail(user.getEmail(), user.getName(), token);
            }
        }
        return new EmailService.DeliveryResult(EmailService.Status.SENT,
                "Jika email terdaftar dan belum terverifikasi, tautan verifikasi baru telah dikirim.");
    }

    @Transactional
    public EmailService.DeliveryResult requestPasswordReset(String rawEmail, String clientIp) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (!rateLimitService.allowEmailAction("reset", clientIp + ":" + email)) {
            throw new BusinessException("Terlalu banyak permintaan reset password. Silakan tunggu beberapa menit.");
        }
        if (!emailService.isSmtpConfigured()) {
            return new EmailService.DeliveryResult(EmailService.Status.NOT_CONFIGURED,
                    "Server SMTP belum dikonfigurasi sehingga email reset password belum dapat dikirim.");
        }
        List<User> matches = userRepository.findByLoginWithDetails(email);
        if (!matches.isEmpty()) {
            User user = matches.get(0);
            if (Boolean.TRUE.equals(user.getIsActive()) && user.getEmail() != null && !user.getEmail().isBlank()) {
                String token = accountSecurityService.issueToken(
                        user.getBusiness().getId(), user.getId(),
                        AccountSecurityService.TOKEN_PASSWORD_RESET, user.getEmail(),
                        AccountSecurityService.RESET_TOKEN_TTL);
                EmailService.DeliveryResult res = emailService.sendPasswordResetEmail(user.getEmail(), user.getName(), token);
                activityLogService.log(user.getBusiness().getId(), user.getId(), "PASSWORD_RESET_REQUESTED",
                        "Permintaan reset password diajukan.");
                return res;
            }
        }
        return new EmailService.DeliveryResult(EmailService.Status.SENT,
                "Jika email terdaftar di CASHFLOW, tautan untuk mengatur ulang password telah dikirim.");
    }

    @Transactional(readOnly = true)
    public void validateResetToken(String rawToken) {
        accountSecurityService.peekToken(rawToken, AccountSecurityService.TOKEN_PASSWORD_RESET);
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword, String confirmPassword) {
        if (newPassword == null || !newPassword.equals(confirmPassword)) {
            throw new BusinessException("Konfirmasi password baru tidak cocok.");
        }
        AccountSecurityService.TokenValidationResult peek =
                accountSecurityService.peekToken(rawToken, AccountSecurityService.TOKEN_PASSWORD_RESET);
        User user = userRepository.findByIdAndBusinessId(peek.userId, peek.businessId)
                .orElseThrow(() -> new BusinessException("Akun tidak ditemukan."));

        passwordPolicyService.validate(newPassword, user.getUsername(), user.getEmail());

        // Konsumsi token (single-use)
        accountSecurityService.consumeToken(rawToken, AccountSecurityService.TOKEN_PASSWORD_RESET);

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        accountSecurityService.touchUpdatedAt(peek.businessId, user.getId());
        accountSecurityService.revokeUserSessions(user.getId(), null);

        activityLogService.log(peek.businessId, user.getId(), "PASSWORD_RESET",
                "Password berhasil diatur ulang melalui tautan verifikasi dan seluruh sesi lama dicabut.");
    }

    @Transactional
    public void changePassword(Long businessId, Long userId, String currentPassword,
                               String newPassword, String confirmPassword, String currentSessionId) {
        if (currentPassword == null || currentPassword.isBlank()) {
            throw new BusinessException("Password lama wajib diisi.");
        }
        if (newPassword == null || !newPassword.equals(confirmPassword)) {
            throw new BusinessException("Konfirmasi password baru tidak cocok.");
        }
        User user = userRepository.findByIdAndBusinessId(userId, businessId)
                .orElseThrow(() -> new BusinessException("Akun tidak ditemukan."));
        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new BusinessException("Password lama tidak sesuai.");
        }
        if (passwordEncoder.matches(newPassword, user.getPassword())) {
            throw new BusinessException("Password baru tidak boleh sama dengan password lama.");
        }
        passwordPolicyService.validate(newPassword, user.getUsername(), user.getEmail());

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        accountSecurityService.touchUpdatedAt(businessId, userId);
        accountSecurityService.revokeUserSessions(userId, currentSessionId);

        activityLogService.log(businessId, userId, "CHANGE_PASSWORD",
                "Password akun berhasil diubah dan sesi perangkat lain dicabut.");
    }

    @Transactional
    public void updateProfileName(Long businessId, Long userId, String newName) {
        if (newName == null || newName.trim().isEmpty()) {
            throw new BusinessException("Nama lengkap wajib diisi.");
        }
        String trimmed = newName.trim();
        if (trimmed.length() > 100) {
            throw new BusinessException("Nama lengkap maksimal 100 karakter.");
        }
        User user = userRepository.findByIdAndBusinessId(userId, businessId)
                .orElseThrow(() -> new BusinessException("Akun tidak ditemukan."));
        user.setName(trimmed);
        userRepository.save(user);
        accountSecurityService.touchUpdatedAt(businessId, userId);
        activityLogService.log(businessId, userId, "UPDATE_PROFILE", "Nama profil diperbarui.");
    }

    @Transactional
    public EmailService.DeliveryResult requestEmailChange(Long businessId, Long userId, String rawNewEmail, String clientIp) {
        String newEmail = rawNewEmail == null ? "" : rawNewEmail.trim().toLowerCase(Locale.ROOT);
        if (newEmail.isBlank() || !newEmail.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new BusinessException("Format alamat email baru tidak valid.");
        }
        if (!rateLimitService.allowEmailAction("email-change", clientIp + ":" + userId)) {
            throw new BusinessException("Terlalu banyak permintaan ubah email. Silakan tunggu beberapa menit.");
        }
        User user = userRepository.findByIdAndBusinessId(userId, businessId)
                .orElseThrow(() -> new BusinessException("Akun tidak ditemukan."));
        if (newEmail.equalsIgnoreCase(user.getEmail())) {
            throw new BusinessException("Email baru sama dengan email aktif saat ini.");
        }
        if (userRepository.existsByEmailIgnoreCase(newEmail)) {
            throw new BusinessException("Alamat email tersebut sudah digunakan oleh akun lain.");
        }

        accountSecurityService.setPendingEmail(businessId, userId, newEmail);
        String token = accountSecurityService.issueToken(
                businessId, userId,
                AccountSecurityService.TOKEN_EMAIL_CHANGE, newEmail,
                AccountSecurityService.VERIFY_TOKEN_TTL);
        EmailService.DeliveryResult res = emailService.sendEmailChangeVerification(newEmail, user.getName(), token);
        activityLogService.log(businessId, userId, "EMAIL_CHANGE_REQUESTED",
                "Permintaan perubahan email diajukan (menunggu verifikasi).");
        return res;
    }

    @Transactional
    public void confirmEmailChange(String rawToken) {
        AccountSecurityService.TokenValidationResult res =
                accountSecurityService.consumeToken(rawToken, AccountSecurityService.TOKEN_EMAIL_CHANGE);
        String newEmail = res.targetEmail != null ? res.targetEmail.trim().toLowerCase(Locale.ROOT) : "";
        if (newEmail.isBlank()) {
            throw new BusinessException("Email tujuan tidak valid.");
        }
        if (userRepository.existsByEmailIgnoreCase(newEmail)) {
            throw new BusinessException("Email tersebut sudah digunakan oleh akun lain.");
        }
        User user = userRepository.findByIdAndBusinessId(res.userId, res.businessId)
                .orElseThrow(() -> new BusinessException("Akun tidak ditemukan."));
        user.setEmail(newEmail);
        userRepository.save(user);
        accountSecurityService.clearPendingEmail(res.businessId, user.getId());
        activityLogService.log(res.businessId, user.getId(), "EMAIL_CHANGED",
                "Alamat email akun berhasil diperbarui setelah verifikasi.");
    }
}
