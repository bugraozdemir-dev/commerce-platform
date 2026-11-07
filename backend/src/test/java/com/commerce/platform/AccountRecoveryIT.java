package com.commerce.platform;

import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.notifications.infrastructure.OutboxWorker;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.IllegalTransactionStateException;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class AccountRecoveryIT {

    private static final String PASSWORD = "uzun-bir-parola-123";
    private static final String NEW_PASSWORD = "yeni-parola-456789";
    private static final String TERMS = "draft-1";
    private static final Pattern TOKEN = Pattern.compile("#token=([A-Za-z0-9_-]{43})");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired OutboxWorker worker;
    @Autowired EmailOutbox emailOutbox;
    @Autowired CapturingMailConfig.CapturingMailSender mail;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;

    String email;

    @BeforeEach
    void setUp() {
        email = "r-" + UUID.randomUUID() + "@example.com";
        mail.fail = false;
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 50) {
            // önceki testlerden kalan bekleyen e-postaları boşalt
        }
        mail.sent.clear();
    }

    // ---------- yardımcılar
    private Cookie register() throws Exception {
        String body = """
            {"email":"%s","password":"%s","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"%s","marketingConsent":false}
            """.formatted(email, PASSWORD, TERMS);
        MvcResult r = mvc.perform(post("/api/v1/auth/register").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        return r.getResponse().getCookie("CUSTOMER_SESSION");
    }

    private ResultActions postJson(String path, String json) throws Exception {
        return mvc.perform(post(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions login(String pw) throws Exception {
        return postJson("/api/v1/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + pw + "\"}");
    }

    private ResultActions forgot() throws Exception {
        return postJson("/api/v1/auth/forgot-password", "{\"email\":\"" + email + "\"}");
    }

    private ResultActions reset(String token, String pw) throws Exception {
        return postJson("/api/v1/auth/reset-password", "{\"token\":\"" + token + "\",\"password\":\"" + pw + "\"}");
    }

    private void drain() {
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 20) {
            // kuyruk boşalana kadar
        }
    }

    private String tokenFromMail(String subjectPart) {
        drain();
        SimpleMailMessage m = mail.sent.stream()
            .filter(x -> email.equals(x.getTo()[0]) && x.getSubject().contains(subjectPart))
            .reduce((a, b) -> b).orElseThrow(() -> new AssertionError("e-posta yok: " + subjectPart));
        Matcher matcher = TOKEN.matcher(m.getText());
        assertThat(matcher.find()).as("e-postada token bağlantısı").isTrue();
        return matcher.group(1);
    }

    private int emailsTo(String recipient, String subjectPart) {
        drain();
        return (int) mail.sent.stream().filter(m -> recipient.equals(m.getTo()[0]) && m.getSubject().contains(subjectPart)).count();
    }

    private String resetToken() throws Exception {
        forgot().andExpect(status().isAccepted());
        return tokenFromMail("sıfırlama");
    }

    private UUID outboxIdFor(String to) {
        return jdbc.queryForObject("select id from outbox_events where payload->>'to' = ? order by created_at desc limit 1",
            UUID.class, to);
    }

    // ---------- e-posta doğrulama
    @Test
    void verificationLinkVerifiesEmailOnce() throws Exception {
        Cookie session = register();
        String token = tokenFromMail("doğrula");

        postJson("/api/v1/auth/verify-email", "{\"token\":\"" + token + "\"}").andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/me").cookie(session)).andExpect(jsonPath("$.emailVerified").value(true));

        postJson("/api/v1/auth/verify-email", "{\"token\":\"" + token + "\"}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void rawTokenIsNeverStored() throws Exception {
        register();
        String token = tokenFromMail("doğrula");
        assertThat(jdbc.queryForObject("select count(*) from customer_tokens where token_hash = ?", Integer.class, token)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from customer_tokens where token_hash !~ '^[0-9a-f]{64}$'", Integer.class)).isZero();
        // Gönderilen outbox kaydının içeriği silinmiş olmalı:
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like ?", Integer.class, "%" + token + "%")).isZero();
    }

    @Test
    void resendVerificationHasCooldown() throws Exception {
        Cookie session = register();
        mvc.perform(post("/api/v1/auth/resend-verification").with(csrf()).cookie(session))
            .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        jdbc.update("update customer_tokens set created_at = now() - interval '10 minutes'");
        mvc.perform(post("/api/v1/auth/resend-verification").with(csrf()).cookie(session)).andExpect(status().isNoContent());
    }

    // ---------- şifre sıfırlama
    @Test
    void forgotPasswordIsNeutralForUnknownEmail() throws Exception {
        postJson("/api/v1/auth/forgot-password", "{\"email\":\"yok-" + UUID.randomUUID() + "@example.com\"}")
            .andExpect(status().isAccepted());
    }

    @Test
    void passwordResetFlowChangesPasswordAndEndsOldSessions() throws Exception {
        Cookie oldSession = register();
        String token = resetToken();

        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/me").cookie(oldSession)).andExpect(status().isUnauthorized());
        login(PASSWORD).andExpect(status().isUnauthorized());
        login(NEW_PASSWORD).andExpect(status().isOk());
        reset(token, "baska-bir-parola-789").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        assertThat(emailsTo(email, "değiştirildi")).isEqualTo(1); // bildirim e-postası gitti (bağlantı içermez)
    }

    @Test
    void weakPasswordDoesNotConsumeTheToken() throws Exception {
        register();
        String token = resetToken();
        // Şifre e-posta adresinin aynısı: DTO'dan geçer, servis reddeder; işlem geri alınır.
        reset(token, email).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        register();
        String token = resetToken();
        jdbc.update("update customer_tokens set expires_at = now() - interval '1 minute'");
        reset(token, NEW_PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void resetRequestsAreLimitedPerHour() throws Exception {
        register();
        for (int i = 0; i < 5; i++) {
            forgot().andExpect(status().isAccepted());
        }
        Integer issued = jdbc.queryForObject("""
            select count(*) from customer_tokens t join customers c on c.id = t.customer_id
             where c.email = ? and t.purpose = 'PASSWORD_RESET'""", Integer.class, email);
        assertThat(issued).isEqualTo(3);
    }

    @Test
    void resetDoesNotEndAnAdminSessionWithTheSameEmail() throws Exception {
        Cookie customerSession = register();
        adminUsers.save(new AdminUser(email, encoder.encode("admin-parola-12345"), AdminRole.OWNER));
        MvcResult adminLogin = postJson("/api/v1/admin/auth/login",
            "{\"email\":\"" + email + "\",\"password\":\"admin-parola-12345\"}").andExpect(status().isOk()).andReturn();
        Cookie adminSession = adminLogin.getResponse().getCookie("ADMIN_SESSION");

        reset(resetToken(), NEW_PASSWORD).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/me").cookie(customerSession)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/auth/me").cookie(adminSession)).andExpect(status().isOk());
    }

    // ---------- outbox
    @Test
    void failedSendIsRetriedAndEventuallySucceeds() throws Exception {
        mail.fail = true;
        register();
        worker.processBatch();
        UUID id = outboxIdFor(email);
        assertThat(jdbc.queryForObject("select attempts from outbox_events where id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select status from outbox_events where id = ?", String.class, id)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select next_attempt_at > now() from outbox_events where id = ?", Boolean.class, id)).isTrue();

        mail.fail = false;
        jdbc.update("update outbox_events set next_attempt_at = now() where id = ?", id);
        worker.processBatch();
        assertThat(jdbc.queryForObject("select status from outbox_events where id = ?", String.class, id)).isEqualTo("SENT");
        assertThat(mail.sent.stream().anyMatch(m -> email.equals(m.getTo()[0]))).isTrue();
    }

    @Test
    void permanentlyFailingEventBecomesDeadAndPayloadIsScrubbed() throws Exception {
        mail.fail = true;
        register();
        UUID id = outboxIdFor(email);
        worker.processBatch();
        for (int i = 0; i < 7; i++) {
            jdbc.update("update outbox_events set next_attempt_at = now() where id = ?", id);
            worker.processBatch();
        }
        assertThat(jdbc.queryForObject("select status from outbox_events where id = ?", String.class, id)).isEqualTo("DEAD");
        assertThat(jdbc.queryForObject("select payload->>'scrubbed' from outbox_events where id = ?", String.class, id)).isEqualTo("true");
        assertThat(jdbc.queryForObject("select last_error from outbox_events where id = ?", String.class, id)).isNotBlank();
    }

    @Test
    void outboxRefusesToWorkOutsideATransaction() {
        assertThatThrownBy(() -> emailOutbox.enqueue("a@example.com", "konu", "gövde"))
            .isInstanceOf(IllegalTransactionStateException.class);
    }
}
