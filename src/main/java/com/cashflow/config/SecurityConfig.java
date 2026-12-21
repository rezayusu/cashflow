package com.cashflow.config;

import com.cashflow.security.AuthFailureHandler;
import com.cashflow.security.CustomUserDetailsService;
import com.cashflow.security.LoginRateLimitFilter;
import com.cashflow.security.RoleBasedAuthSuccessHandler;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final RoleBasedAuthSuccessHandler successHandler;
    private final AuthFailureHandler failureHandler;
    private final LoginRateLimitFilter loginRateLimitFilter;
    private final CustomUserDetailsService userDetailsService;
    private final SessionRegistry sessionRegistry;
    private final String rememberMeKey;
    private final boolean cookieSecure;

    public SecurityConfig(RoleBasedAuthSuccessHandler successHandler,
                          AuthFailureHandler failureHandler,
                          LoginRateLimitFilter loginRateLimitFilter,
                          CustomUserDetailsService userDetailsService,
                          SessionRegistry sessionRegistry,
                          @Value("${cashflow.auth.remember-me-key}") String rememberMeKey,
                          @Value("${server.servlet.session.cookie.secure:false}") boolean cookieSecure) {
        this.successHandler = successHandler;
        this.failureHandler = failureHandler;
        this.loginRateLimitFilter = loginRateLimitFilter;
        this.userDetailsService = userDetailsService;
        this.sessionRegistry = sessionRegistry;
        this.rememberMeKey = rememberMeKey;
        this.cookieSecure = cookieSecure;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .addFilterBefore(loginRateLimitFilter, UsernamePasswordAuthenticationFilter.class)
            .csrf(csrf -> csrf
                .ignoringRequestMatchers("/api/qris/notify", "/api/midtrans/notification"))
            .headers(headers -> headers
                .frameOptions(frame -> frame.deny())
                .contentTypeOptions(c -> {})
                .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/login", "/register",
                        "/verify-email", "/resend-verification",
                        "/forgot-password", "/reset-password", "/verify-email-change",
                        "/error", "/error/**", "/api/qris/notify", "/api/midtrans/notification",
                        "/css/**", "/js/**", "/vendor/**", "/images/**", "/icons/**", "/uploads/**", "/favicon.ico")
                    .permitAll()
                // Owner only
                .requestMatchers("/users/**", "/settings/**").hasRole("OWNER")
                // Owner & Admin
                .requestMatchers("/products/**", "/categories/**", "/inventory/**",
                        "/finance/**", "/reports/**", "/customers/**", "/suppliers/**", "/purchases/**")
                    .hasAnyRole("OWNER", "ADMIN")
                // Owner, Admin & Cashier
                .requestMatchers("/dashboard/**", "/cashier/**", "/transactions/**",
                        "/shifts/**", "/profile/**", "/help/**", "/api/onboarding/**")
                    .hasAnyRole("OWNER", "ADMIN", "CASHIER")
                .anyRequest().authenticated())
            .formLogin(form -> form
                .loginPage("/login")
                .successHandler(successHandler)
                .failureHandler(failureHandler)
                .permitAll())
            .rememberMe(rem -> rem
                .key(rememberMeKey)
                .rememberMeCookieName("CASHFLOW_REMEMBER_ME")
                .rememberMeParameter("remember-me")
                .tokenValiditySeconds(14 * 24 * 60 * 60)
                .useSecureCookie(cookieSecure)
                .userDetailsService(userDetailsService))
            .sessionManagement(session -> session
                .sessionFixation(fix -> fix.migrateSession())
                .maximumSessions(-1)
                .expiredUrl("/login?expired")
                .sessionRegistry(sessionRegistry))
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout")
                .invalidateHttpSession(true)
                .clearAuthentication(true)
                .deleteCookies("CASHFLOW_SESSION", "JSESSIONID", "CASHFLOW_REMEMBER_ME"))
            .exceptionHandling(ex -> ex
                .accessDeniedHandler((request, response, accessDeniedException) ->
                        response.sendError(HttpServletResponse.SC_FORBIDDEN)));
        return http.build();
    }
}
