package com.cashflow.security;

import com.cashflow.entity.Business;
import com.cashflow.entity.BusinessSetting;
import com.cashflow.entity.Role;
import com.cashflow.entity.User;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.repository.UserRepository;
import com.cashflow.service.AccountSecurityService;
import com.cashflow.service.EmailService;
import com.cashflow.service.LoginRateLimitService;
import com.cashflow.service.PasswordPolicyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pengujian keamanan autentikasi CASHFLOW:
 * - Kebijakan password (min 12 karakter, anti password umum, anti identitas akun)
 * - BCrypt(12) hashing & verifikasi
 * - Token verifikasi & reset password (SHA-256 hash, single-use, expiry, type-check)
 * - Rate limiting login & email action
 * - Account lockout setelah 5 gagal login
 * - Pemblokiran akun UNVERIFIED / LOCKED / DISABLED di CustomUserDetails
 * - Kejujuran EmailService saat SMTP belum dikonfigurasi
 */
class SecureAuthSecurityTest {

    private PasswordPolicyService passwordPolicy;
    private LoginRateLimitService rateLimit;
    private AccountSecurityService accountSecurity;
    private BusinessSetting inMemorySetting;

    @BeforeEach
    void setUp() {
        passwordPolicy = new PasswordPolicyService();
        rateLimit = new LoginRateLimitService();

        Business biz = new Business();
        biz.setId(99L);
        biz.setName("Test Biz");

        inMemorySetting = new BusinessSetting();
        inMemorySetting.setBusiness(biz);
        inMemorySetting.setSettings("{}");

        BusinessSettingRepository settingRepo = (BusinessSettingRepository) Proxy.newProxyInstance(
                BusinessSettingRepository.class.getClassLoader(),
                new Class<?>[]{BusinessSettingRepository.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "findByBusinessId" -> Long.valueOf(99L).equals(args[0])
                            ? Optional.of(inMemorySetting) : Optional.empty();
                    case "findAll" -> List.of(inMemorySetting);
                    case "save" -> {
                        inMemorySetting = (BusinessSetting) args[0];
                        yield inMemorySetting;
                    }
                    default -> null;
                }
        );

        UserRepository userRepo = (UserRepository) Proxy.newProxyInstance(
                UserRepository.class.getClassLoader(),
                new Class<?>[]{UserRepository.class},
                (proxy, method, args) -> Optional.empty()
        );

        accountSecurity = new AccountSecurityService(settingRepo, userRepo, new SessionRegistryImpl());
    }

    @Test
    void passwordPolicy_rejectsWeakShortTooLongCommonAndIdentityPasswords() {
        assertThrows(BusinessException.class, () -> passwordPolicy.validate("Short1!", "budi", "budi@toko.id"));
        assertThrows(BusinessException.class, () -> passwordPolicy.validate("TerlaluPanjang123!", "budi", "budi@toko.id"));
        assertThrows(BusinessException.class, () -> passwordPolicy.validate("password123", "budi", "budi@toko.id"));
        assertThrows(BusinessException.class, () -> passwordPolicy.validate("aaaaaaaa", "budi", "budi@toko.id"));
        assertThrows(BusinessException.class, () -> passwordPolicy.validate("OnlyLetters", "budi", "budi@toko.id"));
        assertThrows(BusinessException.class, () -> passwordPolicy.validate("BudiShop26!", "budi", "x@toko.id"));
        assertThrows(BusinessException.class, () -> passwordPolicy.validate("Kasirut99!", "user1", "kasirut@toko.id"));

        assertDoesNotThrow(() -> passwordPolicy.validate("Kopi#2026!", "budi", "budi@toko.id"));
    }

    @Test
    void bcryptStrength12_hashesAndMatchesNeverPlaintext() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);
        String raw = "KopiSusu#2026Aman";
        String hash = encoder.encode(raw);
        assertNotEquals(raw, hash);
        assertTrue(hash.startsWith("$2a$12$") || hash.startsWith("$2b$12$"));
        assertTrue(encoder.matches(raw, hash));
        assertFalse(encoder.matches("SalahPassword123!", hash));
    }

    @Test
    void tokens_areStoredAsSha256Hash_singleUse_andRejectExpiredOrWrongType() {
        String rawToken = accountSecurity.issueToken(
                99L, 7L, AccountSecurityService.TOKEN_PASSWORD_RESET, "a@b.com", Duration.ofMinutes(30));

        // Token mentah TIDAK boleh tersimpan di JSONB database
        assertFalse(inMemorySetting.getSettings().contains(rawToken));
        assertTrue(inMemorySetting.getSettings().contains(AccountSecurityService.sha256Hex(rawToken)));

        // Tipe token salah harus ditolak
        assertThrows(BusinessException.class,
                () -> accountSecurity.consumeToken(rawToken, AccountSecurityService.TOKEN_EMAIL_VERIFY));

        // Konsumsi pertama berhasil
        AccountSecurityService.TokenValidationResult res =
                accountSecurity.consumeToken(rawToken, AccountSecurityService.TOKEN_PASSWORD_RESET);
        assertEquals(7L, res.userId);
        assertEquals(99L, res.businessId);

        // Reuse token yang sama harus ditolak
        assertThrows(BusinessException.class,
                () -> accountSecurity.consumeToken(rawToken, AccountSecurityService.TOKEN_PASSWORD_RESET));

        // Token kedaluwarsa harus ditolak
        String expiredToken = accountSecurity.issueToken(
                99L, 7L, AccountSecurityService.TOKEN_EMAIL_VERIFY, "a@b.com", Duration.ofSeconds(-5));
        assertThrows(BusinessException.class,
                () -> accountSecurity.consumeToken(expiredToken, AccountSecurityService.TOKEN_EMAIL_VERIFY));
    }

    @Test
    void accountLockout_triggersAfter5FailedAttempts_andResetsOnSuccess() {
        for (int i = 1; i <= 4; i++) {
            assertFalse(accountSecurity.recordFailedLogin(99L, 10L));
            assertFalse(accountSecurity.getUserState(99L, 10L).isCurrentlyLocked());
        }
        assertTrue(accountSecurity.recordFailedLogin(99L, 10L));
        assertTrue(accountSecurity.getUserState(99L, 10L).isCurrentlyLocked());

        accountSecurity.recordSuccessfulLogin(99L, 10L);
        AccountSecurityService.UserSecurityState after = accountSecurity.getUserState(99L, 10L);
        assertFalse(after.isCurrentlyLocked());
        assertEquals(0, after.failedAttempts);
        assertNotNull(after.lastLoginAt);
    }

    @Test
    void rateLimiter_blocksExcessiveLoginAndEmailRequests() {
        for (int i = 0; i < 15; i++) {
            assertFalse(rateLimit.isLoginIpBlocked("192.168.1.50"));
            rateLimit.recordLoginAttempt("192.168.1.50");
        }
        assertTrue(rateLimit.isLoginIpBlocked("192.168.1.50"));
        assertFalse(rateLimit.isLoginIpBlocked("192.168.1.51"));

        assertTrue(rateLimit.allowEmailAction("reset", "user@toko.id"));
        assertTrue(rateLimit.allowEmailAction("reset", "user@toko.id"));
        assertTrue(rateLimit.allowEmailAction("reset", "user@toko.id"));
        assertFalse(rateLimit.allowEmailAction("reset", "user@toko.id"));
    }

    @Test
    void customUserDetails_blocksUnverifiedLockedAndDisabledAccounts() {
        Business biz = new Business();
        biz.setId(1L);
        biz.setName("Toko Aman");
        Role role = new Role();
        role.setName("OWNER");

        User u = new User();
        u.setId(5L);
        u.setBusiness(biz);
        u.setRole(role);
        u.setName("Budi");
        u.setUsername("budi");
        u.setEmail("budi@toko.id");
        u.setPassword("$2a$12$dummy");
        u.setIsActive(true);

        assertTrue(new CustomUserDetails(u, true, false).isEnabled());
        assertTrue(new CustomUserDetails(u, true, false).isAccountNonLocked());

        // UNVERIFIED tidak boleh login
        assertFalse(new CustomUserDetails(u, false, false).isEnabled());
        // LOCKED tidak boleh login
        assertFalse(new CustomUserDetails(u, true, true).isAccountNonLocked());
        // DISABLED tidak boleh login
        u.setIsActive(false);
        assertFalse(new CustomUserDetails(u, true, false).isEnabled());
    }

    @Test
    @SuppressWarnings("unchecked")
    void emailService_reportsNotConfiguredHonestlyWhenSmtpHostBlank() {
        ObjectProvider<JavaMailSender> emptyProvider = (ObjectProvider<JavaMailSender>) Proxy.newProxyInstance(
                ObjectProvider.class.getClassLoader(),
                new Class<?>[]{ObjectProvider.class},
                (p, m, a) -> null
        );
        EmailService mailService = new EmailService(emptyProvider, "", "no-reply@cashflow.local", "http://localhost:8080");
        assertFalse(mailService.isSmtpConfigured());
        EmailService.DeliveryResult res = mailService.sendVerificationEmail("user@toko.id", "Budi", "dummy-token");
        assertEquals(EmailService.Status.NOT_CONFIGURED, res.status());
        assertFalse(res.isSent());
    }
}
