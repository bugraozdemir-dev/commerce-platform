package com.commerce.platform.identity;

import com.commerce.platform.identity.domain.Customer;
import com.commerce.platform.identity.domain.CustomerStatus;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public final class CustomerPrincipal implements UserDetails, CredentialsContainer {

    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String email;
    private final String firstName;
    private final String lastName;
    private final boolean enabled;
    private final boolean nonLocked;
    private String passwordHash;

    private CustomerPrincipal(UUID id, String email, String firstName, String lastName,
                              String passwordHash, boolean enabled, boolean nonLocked) {
        this.id = id;
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
        this.passwordHash = passwordHash;
        this.enabled = enabled;
        this.nonLocked = nonLocked;
    }

    public static CustomerPrincipal from(Customer c) {
        boolean locked = c.getLockedUntil() != null && c.getLockedUntil().isAfter(Instant.now());
        return new CustomerPrincipal(c.getId(), c.getEmail(), c.getFirstName(), c.getLastName(),
            c.getPasswordHash(), c.getStatus() == CustomerStatus.ACTIVE, !locked);
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }

    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }
    @Override public String getPassword() { return passwordHash; }
    @Override public String getUsername() { return email; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return nonLocked; }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return enabled; }
    @Override public void eraseCredentials() { this.passwordHash = null; }
}
