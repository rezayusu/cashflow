package com.cashflow.security;

import com.cashflow.entity.User;
import com.cashflow.repository.UserRepository;
import com.cashflow.service.AccountSecurityService;
import com.cashflow.service.ActivityLogService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * Menangani kegagalan autentikasi secara aman:
 * - Mencatat kegagalan & mengunci akun sementara setelah 5 percobaan gagal.
 * - Menggunakan pesan error generik agar tidak membocorkan keberadaan email/username.
 * - Tidak pernah mencatat password ke log.
 */
@Component
public class AuthFailureHandler implements AuthenticationFailureHandler {

    private final UserRepository userRepository;
    private final AccountSecurityService securityService;
    private final ActivityLogService activityLogService;

    public AuthFailureHandler(UserRepository userRepository,
                              AccountSecurityService securityService,
                              ActivityLogService activityLogService) {
        this.userRepository = userRepository;
        this.securityService = securityService;
        this.activityLogService = activityLogService;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request,
                                        HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        String login = request.getParameter("username");
        String ctx = request.getContextPath();

        if (exception instanceof LockedException) {
            response.sendRedirect(ctx + "/login?locked");
            return;
        }

        if (exception instanceof DisabledException) {
            if (isUnverifiedAccount(login)) {
                response.sendRedirect(ctx + "/login?unverified");
                return;
            }
            response.sendRedirect(ctx + "/login?error");
            return;
        }

        if (exception instanceof BadCredentialsException && login != null && !login.isBlank()) {
            List<User> matches = userRepository.findByLoginWithDetails(login.trim());
            if (!matches.isEmpty()) {
                User user = matches.get(0);
                boolean lockedNow = securityService.recordFailedLogin(user.getBusiness().getId(), user.getId());
                if (lockedNow) {
                    activityLogService.log(user.getBusiness().getId(), user.getId(), "ACCOUNT_LOCKED",
                            "Akun dikunci sementara selama 15 menit karena terlalu banyak percobaan login gagal.");
                    response.sendRedirect(ctx + "/login?locked");
                    return;
                }
                activityLogService.log(user.getBusiness().getId(), user.getId(), "LOGIN_FAILED",
                        "Percobaan login gagal dari IP " + request.getRemoteAddr());
            }
        }

        response.sendRedirect(ctx + "/login?error");
    }

    private boolean isUnverifiedAccount(String login) {
        if (login == null || login.isBlank()) return false;
        List<User> matches = userRepository.findByLoginWithDetails(login.trim());
        if (matches.isEmpty()) return false;
        User user = matches.get(0);
        if (!Boolean.TRUE.equals(user.getIsActive())) return false;
        return !securityService.getUserState(user.getBusiness().getId(), user.getId()).emailVerified;
    }
}
