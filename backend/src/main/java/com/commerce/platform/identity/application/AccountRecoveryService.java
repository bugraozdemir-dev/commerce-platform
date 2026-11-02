package com.commerce.platform.identity.application;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.identity.domain.Customer;
import com.commerce.platform.identity.domain.CustomerRepository;
import com.commerce.platform.identity.domain.CustomerStatus;
import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.shared.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AccountRecoveryService {

    static final Duration VERIFY_TTL = Duration.ofHours(24);
    static final Duration RESET_TTL = Duration.ofHours(1);
    static final Duration RESEND_COOLDOWN = Duration.ofMinutes(2);
    static final int RESET_LIMIT_PER_HOUR = 3;

    private final CustomerRepository customers;
    private final CustomerTokens tokens;
    private final EmailOutbox outbox;
    private final PasswordEncoder encoder;
    private final FindByIndexNameSessionRepository<? extends Session> sessions;
    private final String baseUrl;
    private final String storeName;

    AccountRecoveryService(CustomerRepository customers, CustomerTokens tokens, EmailOutbox outbox, PasswordEncoder encoder,
                           FindByIndexNameSessionRepository<? extends Session> sessions,
                           @Value("${app.public.base-url}") String baseUrl,
                           @Value("${app.public.store-name}") String storeName) {
        this.customers = customers;
        this.tokens = tokens;
        this.outbox = outbox;
        this.encoder = encoder;
        this.sessions = sessions;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.storeName = storeName;
    }

    /** Kayıt işleminin içinden de çağrılır (aynı işlemde token + outbox kaydı). */
    @Transactional
    public void sendVerification(Customer c) {
        String token = tokens.issue(c.getId(), CustomerTokens.VERIFY, VERIFY_TTL);
        outbox.enqueue(c.getEmail(), "E-posta adresinizi doğrulayın",
            "Merhaba " + c.getFirstName() + ",\n\n" + storeName + " hesabınızın e-posta adresini doğrulamak için "
                + "aşağıdaki bağlantıyı açın. Bağlantı 24 saat geçerlidir.\n\n"
                + link("/hesap/e-posta-dogrula", token)
                + "\n\nBu hesabı siz oluşturmadıysanız bu e-postayı yok sayabilirsiniz.");
    }

    @Transactional
    public void resendVerification(UUID customerId) {
        Customer c = customers.findById(customerId).orElseThrow(() -> ApiException.notFound("Hesap"));
        if (c.getEmailVerifiedAt() != null) {
            return;
        }
        if (tokens.countRecent(c.getId(), CustomerTokens.VERIFY, RESEND_COOLDOWN) > 0) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS", "Lütfen birkaç dakika sonra tekrar deneyin.");
        }
        sendVerification(c);
    }

    @Transactional
    public void verifyEmail(String token) {
        UUID id = tokens.consume(token, CustomerTokens.VERIFY).orElseThrow(AccountRecoveryService::invalidToken);
        Customer c = customers.findById(id).orElseThrow(AccountRecoveryService::invalidToken);
        c.markEmailVerified();
        customers.save(c);
    }

    /** Nötr: e-posta kayıtlı olsun olmasın çağıran aynı sonucu görür. Saatte en fazla 3 istek işlenir. */
    @Transactional
    public void requestPasswordReset(String email) {
        customers.findByEmail(email.trim().toLowerCase(Locale.ROOT)).ifPresent(c -> {
            if (c.getStatus() != CustomerStatus.ACTIVE
                || tokens.countRecent(c.getId(), CustomerTokens.RESET, Duration.ofHours(1)) >= RESET_LIMIT_PER_HOUR) {
                return;
            }
            String token = tokens.issue(c.getId(), CustomerTokens.RESET, RESET_TTL);
            outbox.enqueue(c.getEmail(), "Şifre sıfırlama isteği",
                "Merhaba " + c.getFirstName() + ",\n\nŞifrenizi sıfırlamak için aşağıdaki bağlantıyı açın. "
                    + "Bağlantı 1 saat geçerlidir ve yalnızca bir kez kullanılabilir.\n\n"
                    + link("/hesap/sifre-sifirla", token)
                    + "\n\nBu isteği siz yapmadıysanız bu e-postayı yok sayın; şifreniz değişmeyecektir.");
        });
    }

    /**
     * Şifre kuralları token tüketildikten sonra denetlenir; kural hatasında işlem geri alınır ve token geçerli kalır.
     */
    @Transactional
    public void resetPassword(String token, String newPassword) {
        UUID id = tokens.consume(token, CustomerTokens.RESET).orElseThrow(AccountRecoveryService::invalidToken);
        Customer c = customers.findById(id).orElseThrow(AccountRecoveryService::invalidToken);
        PasswordRules.check(newPassword, c.getEmail());

        c.changePassword(encoder.encode(newPassword));
        c.markEmailVerified(); // e-postadaki bağlantıyı açabilmek, adresin sahibi olmayı kanıtlar
        customers.save(c);
        tokens.revokeAll(id);
        revokeCustomerSessions(c.getEmail());
        outbox.enqueue(c.getEmail(), "Şifreniz değiştirildi",
            "Merhaba " + c.getFirstName() + ",\n\n" + storeName + " hesabınızın şifresi değiştirildi.\n\n"
                + "Bu işlemi siz yapmadıysanız hemen \"şifremi unuttum\" ile yeni bir şifre belirleyin ve bizimle iletişime geçin.");
    }

    /** Yalnızca MÜŞTERİ oturumlarını siler: aynı e-postayı kullanan bir admin oturumu etkilenmez. */
    private void revokeCustomerSessions(String email) {
        for (Map.Entry<String, ? extends Session> e : sessions.findByPrincipalName(email).entrySet()) {
            Object context = e.getValue().getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
            if (context instanceof SecurityContext sc && sc.getAuthentication() != null
                && sc.getAuthentication().getPrincipal() instanceof CustomerPrincipal) {
                sessions.deleteById(e.getKey());
            }
        }
    }

    private String link(String path, String token) {
        return baseUrl + path + "#token=" + token; // '#' sonrası sunucuya ve referrer'a gitmez
    }

    private static ApiException invalidToken() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TOKEN", "Bağlantı geçersiz veya süresi dolmuş.");
    }
}
