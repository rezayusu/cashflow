package com.cashflow.security;

import com.cashflow.service.AccountSecurityService;
import com.cashflow.service.ActivityLogService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Handler sukses login:
 * - Mencatat waktu login terakhir & mereset counter gagal login.
 * - Mencatat aktivitas LOGIN ke activity_logs.
 * - Mengarahkan ke path internal yang aman (mencegah open redirect).
 */
@Component
public class RoleBasedAuthSuccessHandler implements AuthenticationSuccessHandler {

    private final AccountSecurityService securityService;
    private final ActivityLogService activityLogService;

    public RoleBasedAuthSuccessHandler(AccountSecurityService securityService,
                                       ActivityLogService activityLogService) {
        this.securityService = securityService;
        this.activityLogService = activityLogService;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        if (authentication.getPrincipal() instanceof CustomUserDetails user) {
            securityService.recordSuccessfulLogin(user.getBusinessId(), user.getUserId());
            activityLogService.log(user.getBusinessId(), user.getUserId(), "LOGIN",
                    "Login berhasil dari IP " + request.getRemoteAddr());
        }
        response.sendRedirect(request.getContextPath() + "/dashboard");
    }
}
