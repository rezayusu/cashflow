package com.cashflow.service;

import com.cashflow.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;

/**
 * Validasi kebijakan keamanan password di sisi backend:
 * 8 sampai 12 karakter, kombinasi huruf + angka/simbol,
 * tidak umum/mudah ditebak, dan tidak memuat identitas akun.
 */
@Service
public class PasswordPolicyService {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 12;

    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "12345678", "123456789", "1234567890", "123456789012",
            "password", "password1", "password12", "password123", "password1234",
            "qwerty12", "qwerty123", "qwerty1234", "qwerty123456",
            "admin123", "admin1234", "admin12345", "admin1234567",
            "cashflow1", "cashflow12", "cashflow123", "cashflow1234", "cashflow2026",
            "iloveyou1", "welcome123", "letmein123", "indonesia1", "rahasia123",
            "aaaaaaaa", "11111111", "00000000", "abcdef12"
    );

    public void validate(String password, String username, String email) {
        if (password == null || password.isBlank()) {
            throw new BusinessException("Password wajib diisi.");
        }
        if (password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) {
            throw new BusinessException("Password harus terdiri dari " + MIN_LENGTH + " sampai " + MAX_LENGTH + " karakter.");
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
