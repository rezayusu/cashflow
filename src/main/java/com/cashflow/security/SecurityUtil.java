package com.cashflow.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtil {

    private SecurityUtil() {}

    public static CustomUserDetails currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details;
        }
        throw new IllegalStateException("Pengguna belum terautentikasi");
    }

    public static Long currentBusinessId() {
        return currentUser().getBusinessId();
    }

    public static Long currentUserId() {
        return currentUser().getUserId();
    }
}
