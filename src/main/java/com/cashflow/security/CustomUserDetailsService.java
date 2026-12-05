package com.cashflow.security;

import com.cashflow.entity.User;
import com.cashflow.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    public CustomUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String login) throws UsernameNotFoundException {
        String trimmed = login == null ? "" : login.trim();
        if (trimmed.isEmpty()) {
            throw new UsernameNotFoundException("Username tidak boleh kosong");
        }
        List<User> matches = userRepository.findByLoginWithDetails(trimmed);
        User user = matches.stream()
                .filter(u -> Boolean.TRUE.equals(u.getIsActive()))
                .findFirst()
                .orElse(matches.isEmpty() ? null : matches.get(0));
        if (user == null) {
            throw new UsernameNotFoundException("Pengguna tidak ditemukan: " + trimmed);
        }
        return new CustomUserDetails(user);
    }
}
