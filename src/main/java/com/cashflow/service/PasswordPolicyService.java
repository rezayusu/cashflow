package com.cashflow.service;

import com.cashflow.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;

/**
 * Validasi kebijakan keamanan password di sisi backend (OWASP ASVS).
 * Minimal 12 karakter, tidak umum/mudah ditebak, dan tidak memuat identitas akun.
 */
@Service
public class PasswordPolicyService {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "123456789012", "1234567890123", "password1234", "password12345",
            "qwertyuiop12", "qwerty123456", "admin1234567", "administrator",
            "cashflow1234", "cashflow2026", "iloveyou1234", "welcome12345",
            "letmein12345", "indonesia123", "rahasia12345", "bisnis123456",
            "aaaaaaaaaaaa", "111111111111", "000000000000", "abcdef123456"
    );

    public void validate(String password, String username, String email) {
        if (password == null || password.isBlank()) {
            throw new BusinessException("Password wajib diisi.");
        }
        if (password.length() < MIN_LENGTH) {
            throw new BusinessException("Password minimal " + MIN_LENGTH + " karakter.");
        }
        if (password.length() > MAX_LENGTH) {
            throw new BusinessException("Password maksimal " + MAX_LENGTH + " karakter.");
        }

        String lower = password.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(lower) || isRepetitive(lower)) {
            throw new BusinessException("Password terlalu umum atau mudah ditebak. Gunakan kombinasi yang lebih kuat.");
        }

        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigitOrSymbol = password.chars().anyMatch(c -> Character.isDigit(c) || !Character.isLetterOrDigit(c));
        if (!hasLetter || !hasDigitOrSymbol) {
            throw new BusinessException("Password harus mengandung kombinasi huruf dan angka atau simbol.");
        }

        if (username != null && username.trim().length() >= 4
                && lower.contains(username.trim().toLowerCase(Locale.ROOT))) {
            throw new BusinessException("Password tidak boleh mengandung username Anda.");
        }
        if (email != null && email.contains("@")) {
            String localPart = email.substring(0, email.indexOf('@')).trim().toLowerCase(Locale.ROOT);
            if (localPart.length() >= 4 && lower.contains(localPart)) {
                throw new BusinessException("Password tidak boleh mengandung bagian dari alamat email Anda.");
            }
        }
    }

    private boolean isRepetitive(String s) {
        long distinct = s.chars().distinct().count();
        return distinct <= 2;
    }
}
