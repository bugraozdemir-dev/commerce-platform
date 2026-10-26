package com.commerce.platform.admin;

import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminStatus;
import com.commerce.platform.admin.domain.AdminUser;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Oturumdaki admin kimliği. Diğer modüller "mevcut admin kim?" için bunu kullanabilir. */
public final class AdminPrincipal implements UserDetails, CredentialsContainer {

    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String email;
    private final AdminRole role;
    private final boolean enabled;
    private final boolean nonLocked;
    private String passwordHash;

    private AdminPrincipal(UUID id, String email, String passwordHash, AdminRole role, boolean enabled, boolean nonLocked) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.enabled = enabled;
        this.nonLocked = nonLocked;
    }

    public static AdminPrincipal from(AdminUser u) {
        boolean locked = u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now());
        return new AdminPrincipal(u.getId(), u.getEmail(), u.getPasswordHash(), u.getRole(),
            u.getStatus() == AdminStatus.ACTIVE, !locked);
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public AdminRole getRole() { return role; }

    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_ADMIN_" + role.name()));
    }
    @Override public String getPassword() { return passwordHash; }
    @Override public String getUsername() { return email; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return nonLocked; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return enabled; }
    @Override public void eraseCredentials() { this.passwordHash = null; }
}
