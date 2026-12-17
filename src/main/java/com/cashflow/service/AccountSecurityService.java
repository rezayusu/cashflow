package com.cashflow.service;

import com.cashflow.entity.BusinessSetting;
import com.cashflow.entity.User;
import com.cashflow.exception.BusinessException;
import com.cashflow.repository.BusinessSettingRepository;
import com.cashflow.repository.UserRepository;
import com.cashflow.security.CustomUserDetails;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Mengelola status keamanan akun (emailVerified, status, lastLoginAt, lockout),
 * token sekali pakai ber-hash SHA-256 (verifikasi email, reset password, ubah email),
 * serta pencabutan session aktif pengguna.
 *
 * Disimpan secara backward-compatible di business_settings.settings (JSONB)
 * agar skema PostgreSQL existing tetap valid tanpa migrasi destruktif.
 */
@Service
public class AccountSecurityService {

    public static final String TOKEN_EMAIL_VERIFY = "EMAIL_VERIFY";
    public static final String TOKEN_PASSWORD_RESET = "PASSWORD_RESET";
    public static final String TOKEN_EMAIL_CHANGE = "EMAIL_CHANGE";

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final Duration LOCKOUT_DURATION = Duration.ofMinutes(15);
    public static final Duration VERIFY_TOKEN_TTL = Duration.ofHours(24);
    public static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(30);

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final BusinessSettingRepository settingRepository;
    private final UserRepository userRepository;
    private final SessionRegistry sessionRegistry;

    public AccountSecurityService(BusinessSettingRepository settingRepository,
                                  UserRepository userRepository,
                                  SessionRegistry sessionRegistry) {
        this.settingRepository = settingRepository;
        this.userRepository = userRepository;
        this.sessionRegistry = sessionRegistry;
    }

    public static class UserSecurityState {
        public boolean emailVerified = true; // default true untuk akun existing agar backward-compatible
        public String status = "ACTIVE";     // ACTIVE | UNVERIFIED | LOCKED | DISABLED
        public String pendingEmail;
        public String lastLoginAt;
        public String updatedAt;
        public int failedAttempts;
        public String lockedUntil;

        public boolean isCurrentlyLocked() {
            if (lockedUntil == null || lockedUntil.isBlank()) return false;
            try {
                return OffsetDateTime.parse(lockedUntil).isAfter(OffsetDateTime.now());
            } catch (Exception e) {
                return false;
            }
        }
    }

    public static class TokenValidationResult {
        public final Long businessId;
        public final Long userId;
        public final String tokenType;
        public final String targetEmail;

        public TokenValidationResult(Long businessId, Long userId, String tokenType, String targetEmail) {
            this.businessId = businessId;
            this.userId = userId;
            this.tokenType = tokenType;
            this.targetEmail = targetEmail;
        }
    }

    @Transactional(readOnly = true)
    public UserSecurityState getUserState(Long businessId, Long userId) {
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        return readStateFromSetting(setting, userId);
    }

    @Transactional
    public void markUnverified(Long businessId, Long userId) {
        updateUserState(businessId, userId, state -> {
            state.emailVerified = false;
            state.status = "UNVERIFIED";
            state.updatedAt = OffsetDateTime.now().toString();
        });
    }

    @Transactional
    public void markVerified(Long businessId, Long userId) {
        updateUserState(businessId, userId, state -> {
            state.emailVerified = true;
            if ("UNVERIFIED".equals(state.status)) {
                state.status = "ACTIVE";
            }
            state.updatedAt = OffsetDateTime.now().toString();
        });
    }

    @Transactional
    public void recordSuccessfulLogin(Long businessId, Long userId) {
        updateUserState(businessId, userId, state -> {
            state.failedAttempts = 0;
            state.lockedUntil = null;
            if ("LOCKED".equals(state.status)) {
                state.status = state.emailVerified ? "ACTIVE" : "UNVERIFIED";
            }
            state.lastLoginAt = OffsetDateTime.now().toString();
        });
    }

    /**
     * Mencatat kegagalan login dan mengunci akun sementara bila melebihi batas.
     * @return true jika akun baru saja terkunci
     */
    @Transactional
    public boolean recordFailedLogin(Long businessId, Long userId) {
        final boolean[] lockedNow = {false};
        updateUserState(businessId, userId, state -> {
            if (state.lockedUntil != null && !state.isCurrentlyLocked()) {
                state.failedAttempts = 0;
                state.lockedUntil = null;
            }
            state.failedAttempts++;
            if (state.failedAttempts >= MAX_FAILED_ATTEMPTS) {
                state.lockedUntil = OffsetDateTime.now().plus(LOCKOUT_DURATION).toString();
                state.status = "LOCKED";
                lockedNow[0] = true;
            }
        });
        return lockedNow[0];
    }

    @Transactional
    public void setPendingEmail(Long businessId, Long userId, String pendingEmail) {
        updateUserState(businessId, userId, state -> {
            state.pendingEmail = pendingEmail;
            state.updatedAt = OffsetDateTime.now().toString();
        });
    }

    @Transactional
    public void clearPendingEmail(Long businessId, Long userId) {
        updateUserState(businessId, userId, state -> {
            state.pendingEmail = null;
            state.emailVerified = true;
            state.updatedAt = OffsetDateTime.now().toString();
        });
    }

    @Transactional
    public void touchUpdatedAt(Long businessId, Long userId) {
        updateUserState(businessId, userId, state -> state.updatedAt = OffsetDateTime.now().toString());
    }

    /**
     * Membuat token acak 256-bit (URL-safe Base64), menyimpan hanya hash SHA-256 ke database,
     * dan membatalkan token lama bertipe sama untuk user tersebut.
     */
    @Transactional
    public String issueToken(Long businessId, Long userId, String tokenType, String targetEmail, Duration ttl) {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String tokenHash = sha256Hex(rawToken);
        String expiresAt = OffsetDateTime.now().plus(ttl).toString();

        BusinessSetting setting = settingRepository.findByBusinessId(businessId)
                .orElseThrow(() -> new BusinessException("Pengaturan usaha tidak ditemukan."));
        Map<String, Object> root = readRoot(setting);
        Map<String, Object> authSec = ensureSection(root);
        List<Map<String, Object>> tokens = ensureTokensList(authSec);

        // Hapus token kadaluarsa dan token lama bertipe sama milik user ini
        OffsetDateTime now = OffsetDateTime.now();
        tokens.removeIf(t -> isExpired(t, now)
                || (Objects.equals(String.valueOf(t.get("userId")), String.valueOf(userId))
                && tokenType.equals(t.get("type"))));

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("hash", tokenHash);
        entry.put("userId", userId);
        entry.put("type", tokenType);
        entry.put("targetEmail", targetEmail);
        entry.put("expiresAt", expiresAt);
        entry.put("used", false);
        entry.put("createdAt", now.toString());
        tokens.add(entry);

        saveRoot(setting, root);
        return rawToken;
    }

    /**
     * Memvalidasi token tanpa mengonsumsinya (misal untuk menampilkan halaman reset password).
     */
    @Transactional(readOnly = true)
    public TokenValidationResult peekToken(String rawToken, String expectedType) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessException("Token tidak valid atau sudah kedaluwarsa.");
        }
        String hash = sha256Hex(rawToken.trim());
        OffsetDateTime now = OffsetDateTime.now();

        for (BusinessSetting setting : settingRepository.findAll()) {
            Map<String, Object> root = readRoot(setting);
            Object secObj = root.get("authSecurity");
            if (!(secObj instanceof Map<?, ?> sec)) continue;
            Object tokObj = sec.get("tokens");
            if (!(tokObj instanceof List<?> list)) continue;

            for (Object item : list) {
                if (!(item instanceof Map<?, ?> t)) continue;
                if (!hash.equals(t.get("hash"))) continue;
                if (!expectedType.equals(t.get("type"))) {
                    throw new BusinessException("Token tidak valid untuk tindakan ini.");
                }
                if (Boolean.TRUE.equals(t.get("used"))) {
                    throw new BusinessException("Token sudah pernah digunakan.");
                }
                if (isExpired(t, now)) {
                    throw new BusinessException("Token sudah kedaluwarsa. Silakan minta tautan baru.");
                }
                Long userId = Long.valueOf(String.valueOf(t.get("userId")));
                String targetEmail = t.get("targetEmail") != null ? String.valueOf(t.get("targetEmail")) : null;
                return new TokenValidationResult(setting.getBusiness().getId(), userId, expectedType, targetEmail);
            }
        }
        throw new BusinessException("Token tidak valid atau sudah kedaluwarsa.");
    }

    /**
     * Memvalidasi DAN mengonsumsi token (single-use).
     */
    @Transactional
    public TokenValidationResult consumeToken(String rawToken, String expectedType) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessException("Token tidak valid atau sudah kedaluwarsa.");
        }
        String hash = sha256Hex(rawToken.trim());
        OffsetDateTime now = OffsetDateTime.now();

        for (BusinessSetting setting : settingRepository.findAll()) {
            Map<String, Object> root = readRoot(setting);
            Object secObj = root.get("authSecurity");
            if (!(secObj instanceof Map<?, ?>)) continue;
            Map<String, Object> authSec = ensureSection(root);
            List<Map<String, Object>> tokens = ensureTokensList(authSec);

            for (Map<String, Object> t : tokens) {
                if (!hash.equals(t.get("hash"))) continue;
                if (!expectedType.equals(t.get("type"))) {
                    throw new BusinessException("Token tidak valid untuk tindakan ini.");
                }
                if (Boolean.TRUE.equals(t.get("used"))) {
                    throw new BusinessException("Token sudah pernah digunakan.");
                }
                if (isExpired(t, now)) {
                    throw new BusinessException("Token sudah kedaluwarsa. Silakan minta tautan baru.");
                }
                t.put("used", true);
                t.put("usedAt", now.toString());
                saveRoot(setting, root);

                Long userId = Long.valueOf(String.valueOf(t.get("userId")));
                String targetEmail = t.get("targetEmail") != null ? String.valueOf(t.get("targetEmail")) : null;
                return new TokenValidationResult(setting.getBusiness().getId(), userId, expectedType, targetEmail);
            }
        }
        throw new BusinessException("Token tidak valid atau sudah kedaluwarsa.");
    }

    /**
     * Mencabut seluruh session aktif milik user (kecuali currentSessionId jika diberikan).
     */
    public int revokeUserSessions(Long userId, String keepSessionId) {
        int count = 0;
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (principal instanceof CustomUserDetails cud && Objects.equals(cud.getUserId(), userId)) {
                for (SessionInformation si : sessionRegistry.getAllSessions(principal, false)) {
                    if (keepSessionId != null && keepSessionId.equals(si.getSessionId())) {
                        continue;
                    }
                    si.expireNow();
                    count++;
                }
            }
        }
        return count;
    }

    public int countActiveSessions(Long userId) {
        int count = 0;
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            if (principal instanceof CustomUserDetails cud && Objects.equals(cud.getUserId(), userId)) {
                count += sessionRegistry.getAllSessions(principal, false).size();
            }
        }
        return Math.max(1, count);
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 tidak tersedia", e);
        }
    }

    // ---------- Helper internal JSONB ----------

    @FunctionalInterface
    private interface StateUpdater {
        void apply(UserSecurityState state);
    }

    private void updateUserState(Long businessId, Long userId, StateUpdater updater) {
        BusinessSetting setting = settingRepository.findByBusinessId(businessId).orElse(null);
        if (setting == null) return;
        Map<String, Object> root = readRoot(setting);
        Map<String, Object> authSec = ensureSection(root);
        Map<String, Object> usersMap = ensureUsersMap(authSec);

        UserSecurityState state = mapToState(usersMap.get(String.valueOf(userId)));
        updater.apply(state);
        usersMap.put(String.valueOf(userId), stateToMap(state));
        saveRoot(setting, root);
    }

    private UserSecurityState readStateFromSetting(BusinessSetting setting, Long userId) {
        if (setting == null) return new UserSecurityState();
        Map<String, Object> root = readRoot(setting);
        Object secObj = root.get("authSecurity");
        if (!(secObj instanceof Map<?, ?> sec)) return new UserSecurityState();
        Object usersObj = sec.get("users");
        if (!(usersObj instanceof Map<?, ?> users)) return new UserSecurityState();
        return mapToState(users.get(String.valueOf(userId)));
    }

    private UserSecurityState mapToState(Object obj) {
        UserSecurityState s = new UserSecurityState();
        if (!(obj instanceof Map<?, ?> m)) return s;
        if (m.get("emailVerified") instanceof Boolean b) s.emailVerified = b;
        if (m.get("status") != null) s.status = String.valueOf(m.get("status"));
        if (m.get("pendingEmail") != null) s.pendingEmail = String.valueOf(m.get("pendingEmail"));
        if (m.get("lastLoginAt") != null) s.lastLoginAt = String.valueOf(m.get("lastLoginAt"));
        if (m.get("updatedAt") != null) s.updatedAt = String.valueOf(m.get("updatedAt"));
        if (m.get("failedAttempts") instanceof Number n) s.failedAttempts = n.intValue();
        if (m.get("lockedUntil") != null) s.lockedUntil = String.valueOf(m.get("lockedUntil"));
        return s;
    }

    private Map<String, Object> stateToMap(UserSecurityState s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("emailVerified", s.emailVerified);
        m.put("status", s.status);
        if (s.pendingEmail != null) m.put("pendingEmail", s.pendingEmail);
        if (s.lastLoginAt != null) m.put("lastLoginAt", s.lastLoginAt);
        if (s.updatedAt != null) m.put("updatedAt", s.updatedAt);
        m.put("failedAttempts", s.failedAttempts);
        if (s.lockedUntil != null) m.put("lockedUntil", s.lockedUntil);
        return m;
    }

    private boolean isExpired(Map<?, ?> t, OffsetDateTime now) {
        Object exp = t.get("expiresAt");
        if (exp == null) return true;
        try {
            return OffsetDateTime.parse(String.valueOf(exp)).isBefore(now);
        } catch (Exception e) {
            return true;
        }
    }

    private Map<String, Object> readRoot(BusinessSetting setting) {
        if (setting == null || setting.getSettings() == null || setting.getSettings().isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return MAPPER.readValue(setting.getSettings(), new TypeReference<>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> ensureSection(Map<String, Object> root) {
        Object existing = root.get("authSecurity");
        if (existing instanceof Map<?, ?> m) {
            Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) m);
            root.put("authSecurity", copy);
            return copy;
        }
        Map<String, Object> fresh = new LinkedHashMap<>();
        root.put("authSecurity", fresh);
        return fresh;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> ensureUsersMap(Map<String, Object> authSec) {
        Object existing = authSec.get("users");
        if (existing instanceof Map<?, ?> m) {
            Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) m);
            authSec.put("users", copy);
            return copy;
        }
        Map<String, Object> fresh = new LinkedHashMap<>();
        authSec.put("users", fresh);
        return fresh;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> ensureTokensList(Map<String, Object> authSec) {
        Object existing = authSec.get("tokens");
        if (existing instanceof List<?> list) {
            List<Map<String, Object>> copy = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    copy.add(new LinkedHashMap<>((Map<String, Object>) m));
                }
            }
            authSec.put("tokens", copy);
            return copy;
        }
        List<Map<String, Object>> fresh = new ArrayList<>();
        authSec.put("tokens", fresh);
        return fresh;
    }

    private void saveRoot(BusinessSetting setting, Map<String, Object> root) {
        try {
            setting.setSettings(MAPPER.writeValueAsString(root));
            settingRepository.save(setting);
        } catch (Exception e) {
            throw new BusinessException("Gagal menyimpan status keamanan akun.");
        }
    }
}
