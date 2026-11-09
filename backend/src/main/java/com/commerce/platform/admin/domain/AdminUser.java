package com.commerce.platform.admin.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Entity
@Table(name = "admin_users")
public class AdminUser {

    @Id
    private UUID id;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AdminRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AdminStatus status;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** Boşsa hesap davetli: kullanıcı henüz şifresini belirlemedi. */
    @Column(name = "password_set_at")
    private Instant passwordSetAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AdminUser() {}

    public AdminUser(String email, String passwordHash, AdminRole role) {
        this.id = UUID.randomUUID();
        this.email = email.toLowerCase(Locale.ROOT);
        this.passwordHash = passwordHash;
        this.role = role;
        this.status = AdminStatus.ACTIVE;
        this.passwordSetAt = Instant.now();
    }

    /** Davetli hesap: hash, kimsenin bilmediği rastgele bir şifrenin hash'idir; kullanıcı bağlantıyla kendi şifresini belirler. */
    public static AdminUser invited(String email, String unusablePasswordHash, AdminRole role) {
        AdminUser u = new AdminUser(email, unusablePasswordHash, role);
        u.passwordSetAt = null;
        return u;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public void changeRole(AdminRole role) { this.role = role; }
    public void changeStatus(AdminStatus status) { this.status = status; }

    /** Şifre belirlenince kilit ve hatalı deneme sayacı da sıfırlanır. */
    public void setPassword(String newHash) {
        this.passwordHash = newHash;
        this.passwordSetAt = Instant.now();
        this.failedLoginCount = 0;
        this.lockedUntil = null;
    }

    public void unlock() {
        this.failedLoginCount = 0;
        this.lockedUntil = null;
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public AdminRole getRole() { return role; }
    public AdminStatus getStatus() { return status; }
    public int getFailedLoginCount() { return failedLoginCount; }
    public Instant getLockedUntil() { return lockedUntil; }
    public Instant getLastLoginAt() { return lastLoginAt; }
    public Instant getPasswordSetAt() { return passwordSetAt; }
    public Instant getCreatedAt() { return createdAt; }
}
