package com.cashflow.security;

import com.cashflow.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public class CustomUserDetails implements UserDetails {

    private final Long userId;
    private final Long businessId;
    private final String businessName;
    private final String fullName;
    private final String username;
    private final String email;
    private final String password;
    private final String roleName;
    private final boolean active;

    public CustomUserDetails(User user) {
        this.userId = user.getId();
        this.businessId = user.getBusiness().getId();
        this.businessName = user.getBusiness().getName();
        this.fullName = user.getName();
        this.username = user.getUsername();
        this.email = user.getEmail();
        this.password = user.getPassword();
        this.roleName = user.getRole().getName();
        this.active = Boolean.TRUE.equals(user.getIsActive());
    }

    public Long getUserId() { return userId; }
    public Long getBusinessId() { return businessId; }
    public String getBusinessName() { return businessName; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getRoleName() { return roleName; }

    public boolean isOwner() { return "OWNER".equals(roleName); }
    public boolean isAdmin() { return "ADMIN".equals(roleName); }
    public boolean isCashier() { return "CASHIER".equals(roleName); }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + roleName));
    }

    @Override
    public String getPassword() { return password; }

    @Override
    public String getUsername() { return username; }

    @Override
    public boolean isAccountNonExpired() { return true; }

    @Override
    public boolean isAccountNonLocked() { return active; }

    @Override
    public boolean isCredentialsNonExpired() { return true; }

    @Override
    public boolean isEnabled() { return active; }
}
