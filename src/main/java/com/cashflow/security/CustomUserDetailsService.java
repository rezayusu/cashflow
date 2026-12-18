package com.cashflow.security;

import com.cashflow.entity.User;
import com.cashflow.repository.UserRepository;
import com.cashflow.service.AccountSecurityService;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final AccountSecurityService securityService;

    public CustomUserDetailsService(UserRepository userRepository,
                                    AccountSecurityService securityService) {
        this.userRepository = userRepository;
        this.securityService = securityService;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String login) throws UsernameNotFoundException {
        String trimmed = login == null ? "" : login.trim();
        if (trimmed.isEmpty()) {
            throw new UsernameNotFoundException("Kredensial login tidak boleh kosong");
        }
        List<User> matches = userRepository.findByLoginWithDetails(trimmed);
        User user = matches.stream()
                .filter(u -> Boolean.TRUE.equals(u.getIsActive()))
                .findFirst()
                .orElse(matches.isEmpty() ? null : matches.get(0));
        if (user == null) {
            throw new UsernameNotFoundException("Kredensial tidak valid");
        }
        AccountSecurityService.UserSecurityState state =
                securityService.getUserState(user.getBusiness().getId(), user.getId());
        return new CustomUserDetails(user, state.emailVerified, state.isCurrentlyLocked());
    }
}
