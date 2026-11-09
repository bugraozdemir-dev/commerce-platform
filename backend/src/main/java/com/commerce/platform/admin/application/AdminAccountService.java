package com.commerce.platform.admin.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.api.AdminUserView;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminStatus;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.admin.infrastructure.AdminSessionRevoker;
import com.commerce.platform.admin.infrastructure.AdminTokenStore;
import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.Hashing;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/** Admin hesap yönetimi (ADR-0025). Yetki kontrolü denetleyicidedir (yalnızca OWNER); kendi şifre işlemleri hariç. */
@Service
@Transactional
public class AdminAccountService {

    private static final Logger log = LoggerFactory.getLogger(AdminAccountService.class);
    private static final Duration INVITE_TTL = Duration.ofHours(72);
    private static final Duration RESET_TTL = Duration.ofHours(2);
    private static final Duration RESEND_GAP = Duration.ofMinutes(1);
    private static final Pattern TOKEN = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AdminUserRepository users;
    private final AdminTokenStore tokens;
    private final AdminSessionRevoker sessions;
    private final PasswordEncoder encoder;
    private final EmailOutbox emails;
    private final AdminAuditService audit;
    private final JdbcTemplate jdbc;
    private final String adminUrl;
    private final String storeName;

    AdminAccountService(AdminUserRepository users, AdminTokenStore tokens, AdminSessionRevoker sessions, PasswordEncoder encoder,
                        EmailOutbox emails, AdminAuditService audit, JdbcTemplate jdbc,
                        @Value("${app.public.admin-url}") String adminUrl, @Value("${app.public.store-name}") String storeName) {
        this.users = users;
        this.tokens = tokens;
        this.sessions = sessions;
        this.encoder = encoder;
        this.emails = emails;
        this.audit = audit;
        this.jdbc = jdbc;
        this.adminUrl = adminUrl.endsWith("/") ? adminUrl.substring(0, adminUrl.length() - 1) : adminUrl;
        this.storeName = storeName;
    }

    @Transactional(readOnly = true)
    public List<AdminUserView> list() {
        return users.findAllByOrderByCreatedAtAsc().stream().map(AdminAccountService::view).toList();
    }

   @Transactional
    public AdminUserView invite(AdminPrincipal admin, String rawEmail, AdminRole role) {
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("ADMIN_EMAIL_TAKEN", "Bu e-posta adresiyle zaten bir yönetici hesabı var.");
        }
        AdminUser user = users.saveAndFlush(AdminUser.invited(email, encoder.encode(randomSecret()), role));
        sendLink(user, "INVITE");
        audit.record(admin, "ADMIN_USER_INVITED", "ADMIN_USER", user.getId().toString(), Map.of("email", email, "role", role.name()));
        return view(user);
    }

    public AdminUserView update(AdminPrincipal admin, UUID id, AdminRole role, boolean active) {
        lockOwnerChanges(); // iki Sahip aynı anda birbirini kapatamasın
        AdminUser target = users.findById(id).orElseThrow(() -> ApiException.notFound("Yönetici"));
        AdminStatus newStatus = active ? AdminStatus.ACTIVE : AdminStatus.DISABLED;
        boolean changed = target.getRole() != role || target.getStatus() != newStatus;
        if (!changed) {
            return view(target);
        }
        if (target.getId().equals(admin.getId())) {
            throw ApiException.badRequest("SELF_CHANGE", "Kendi rolünüzü ya da durumunuzu değiştiremezsiniz.");
        }
        boolean losesOwner = target.getRole() == AdminRole.OWNER && target.getStatus() == AdminStatus.ACTIVE
            && (role != AdminRole.OWNER || newStatus != AdminStatus.ACTIVE);
        if (losesOwner && users.countOtherActiveOwners(target.getId()) == 0) {
            throw ApiException.conflict("LAST_OWNER", "Son aktif Sahip pasife alınamaz ya da rolü düşürülemez.");
        }
        target.changeRole(role);
        target.changeStatus(newStatus);
        users.save(target);
        sessions.revokeAll(target.getEmail()); // eski yetkiyle açık oturum kalmasın
        audit.record(admin, "ADMIN_USER_UPDATED", "ADMIN_USER", id.toString(), Map.of("role", role.name(), "active", active));
        return view(target);
    }

    /** Davetli hesap için davet bağlantısını yeniler; şifresi olan hesap için sıfırlama bağlantısı gönderir. */
    public void sendLink(AdminPrincipal admin, UUID id) {
        AdminUser target = users.findById(id).orElseThrow(() -> ApiException.notFound("Yönetici"));
        if (target.getStatus() != AdminStatus.ACTIVE) {
            throw ApiException.conflict("ADMIN_NOT_ACTIVE", "Pasif hesaba bağlantı gönderilemez. Önce hesabı aktif yapın.");
        }
        boolean invited = target.getPasswordSetAt() == null;
        sendLink(target, invited ? "INVITE" : "RESET");
        audit.record(admin, invited ? "ADMIN_USER_INVITE_RESENT" : "ADMIN_USER_RESET_SENT", "ADMIN_USER", id.toString(), Map.of("email", target.getEmail()));
    }

    /** Herkese açık uç: bağlantıdaki token ile şifre belirler. Geçersiz/süresi dolmuş/kullanılmış token hep aynı hatayı verir. */
    public void setPasswordWithToken(String token, String password) {
        AdminTokenStore.Row row = (token != null && TOKEN.matcher(token).matches() ? tokens.findValidForUpdate(Hashing.sha256Hex(token)) : java.util.Optional.<AdminTokenStore.Row>empty())
            .orElseThrow(AdminAccountService::invalidToken);
        AdminUser user = users.findById(row.adminUserId()).orElseThrow(AdminAccountService::invalidToken);
        if (user.getStatus() != AdminStatus.ACTIVE) {
            throw invalidToken();
        }
        AdminPasswordRules.validate(user.getEmail(), password);
        user.setPassword(encoder.encode(password));
        users.save(user);
        tokens.consume(row.id());
        tokens.invalidateUnused(user.getId());
        sessions.revokeAll(user.getEmail());
        log.info("Yönetici şifresi belirlendi (hesap {}, amaç {})", user.getId(), row.purpose());
    }

    /** Kendi şifreni değiştir: diğer tüm oturumlar kapanır, mevcut oturum açık kalır. */
    public void changeOwnPassword(AdminPrincipal admin, String currentSessionId, String current, String next) {
        AdminUser user = users.findById(admin.getId()).orElseThrow(() -> ApiException.notFound("Yönetici"));
        if (!encoder.matches(current, user.getPasswordHash())) {
            // 401 değil 400: arayüz 401'de girişe yönlendiriyor
            throw ApiException.badRequest("WRONG_PASSWORD", "Mevcut şifre yanlış.");
        }
        AdminPasswordRules.validate(user.getEmail(), next);
        user.setPassword(encoder.encode(next));
        users.save(user);
        sessions.revokeOthers(user.getEmail(), currentSessionId);
        audit.record(admin, "ADMIN_PASSWORD_CHANGED", "ADMIN_USER", user.getId().toString(), Map.of());
    }

    // ---------- iç işlemler
    private void sendLink(AdminUser user, String purpose) {
        Instant last = tokens.lastCreatedAt(user.getId()).orElse(null);
        if (last != null && last.plus(RESEND_GAP).isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LINK_TOO_SOON", "Az önce bir bağlantı gönderildi. Bir dakika sonra tekrar deneyin.");
        }
        tokens.invalidateUnused(user.getId());
        String token = newToken();
        boolean invite = "INVITE".equals(purpose);
        tokens.insert(user.getId(), purpose, Hashing.sha256Hex(token), Instant.now().plus(invite ? INVITE_TTL : RESET_TTL));
        String link = adminUrl + "/set-password#token=" + token; // '#' sonrası sunucuya ve referrer'a gitmez
        emails.enqueue(user.getEmail(), invite ? storeName + " yönetim paneli daveti" : storeName + " yönetim paneli şifre sıfırlama",
            (invite ? "Merhaba,\n\n" + storeName + " yönetim paneline davet edildiniz. Şifrenizi belirlemek için (72 saat geçerli):\n\n"
                : "Merhaba,\n\n" + storeName + " yönetim paneli şifrenizi sıfırlamak için (2 saat geçerli):\n\n")
                + link + "\n\nBu işlemi siz beklemiyorsanız bu e-postayı dikkate almayın.");
    }

    private void lockOwnerChanges() {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, "admin-owner-changes");
    }

    private static ApiException invalidToken() {
        return ApiException.badRequest("INVALID_TOKEN", "Bağlantı geçersiz, süresi dolmuş ya da daha önce kullanılmış.");
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String randomSecret() {
        return newToken(); // 43 karakter: bcrypt'in 72 bayt sınırının altında; kimse bilmez, kullanılamaz
    }

    private static AdminUserView view(AdminUser u) {
        boolean locked = u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now());
        return new AdminUserView(u.getId(), u.getEmail(), u.getRole().name(), u.getStatus() == AdminStatus.ACTIVE,
            u.getPasswordSetAt() == null, locked, u.getLastLoginAt(), u.getCreatedAt());
    }
}
