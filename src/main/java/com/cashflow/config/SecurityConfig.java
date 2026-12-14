package com.cashflow.config;

import com.cashflow.security.RoleBasedAuthSuccessHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final RoleBasedAuthSuccessHandler successHandler;

    public SecurityConfig(RoleBasedAuthSuccessHandler successHandler) {
        this.successHandler = successHandler;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf
                .ignoringRequestMatchers("/api/qris/notify"))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/", "/login", "/register", "/error", "/api/qris/notify",
                        "/css/**", "/js/**", "/vendor/**", "/images/**", "/icons/**", "/uploads/**", "/favicon.ico").permitAll()
                // Owner only
                .requestMatchers("/users/**", "/settings/**").hasRole("OWNER")
                // Owner & Admin
                .requestMatchers("/products/**", "/categories/**", "/inventory/**",
                        "/finance/**", "/reports/**", "/customers/**", "/suppliers/**", "/purchases/**")
                    .hasAnyRole("OWNER", "ADMIN")
                // Owner, Admin & Cashier
                .requestMatchers("/dashboard/**", "/cashier/**", "/transactions/**",
                        "/help/**", "/api/onboarding/**")
                    .hasAnyRole("OWNER", "ADMIN", "CASHIER")
                .anyRequest().authenticated())
            .formLogin(form -> form
                .loginPage("/login")
                .successHandler(successHandler)
                .failureUrl("/login?error")
                .permitAll())
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID"))
            .exceptionHandling(ex -> ex
                .accessDeniedHandler((request, response, accessDeniedException) ->
                        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN)));
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
