package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.notifications.infrastructure.OutboxWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class AdminAccountIT {

    private static final String USERS = "/api/v1/admin/users";
    private static final String PASSWORD = "uzun-bir-yonetici-parolasi-1";
    private static final Pattern TOKEN = Pattern.compile("#token=([A-Za-z0-9_-]{43})");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;
    @Autowired OutboxWorker worker;
    @Autowired CapturingMailConfig.CapturingMailSender mail;

    AdminPrincipal owner;

    @BeforeEach
    void setUp() {
        owner = AdminPrincipal.from(adminUsers.save(new AdminUser("ow-" + UUID.randomUUID() + "@example.com", encoder.encode(PASSWORD), AdminRole.OWNER)));
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 50) {
            // önceki testlerden kalan e-postaları boşalt
        }
        mail.sent.clear();
    }

    private AdminUser account(AdminRole role) {
        return adminUsers.save(new AdminUser("ad-" + UUID.randomUUID() + "@example.com", encoder.encode(PASSWORD), role));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/admin/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"));
    }

    private Cookie sessionOf(String email, String password) throws Exception {
        MvcResult r = login(email, password).andExpect(status().isOk()).andReturn();
        Cookie cookie = r.getResponse().getCookie("ADMIN_SESSION");
        assertThat(cookie).isNotNull();
        return cookie;
    }

    private ResultActions invite(String email, AdminRole role) throws Exception {
        return mvc.perform(post(USERS).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"role\":\"" + role + "\"}"));
    }

    private ResultActions update(UUID id, AdminRole role, boolean active) throws Exception {
        return mvc.perform(put(USERS + "/" + id).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"role\":\"" + role + "\",\"active\":" + active + "}"));
    }

    private ResultActions sendLink(UUID id) throws Exception {
        return mvc.perform(post(USERS + "/" + id + "/send-link").with(user(owner)).with(csrf()));
    }

    private ResultActions setPassword(String token, String password) throws Exception {
        return mvc.perform(post("/api/v1/admin/auth/set-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"token\":\"" + token + "\",\"password\":\"" + password + "\"}"));
    }

    private String tokenMailedTo(String email) {
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 20) {
            // kuyruk boşalana kadar
        }
        SimpleMailMessage m = mail.sent.stream().filter(x -> email.equals(x.getTo()[0])).reduce((a, b) -> b).orElseThrow();
        Matcher matcher = TOKEN.matcher(m.getText());
        assertThat(matcher.find()).as("e-postada token bağlantısı").isTrue();
        return matcher.group(1);
    }

    private ResultActions ordersWith(Cookie session) throws Exception {
        return mvc.perform(get("/api/v1/admin/orders").cookie(session));
    }

    private UUID idOf(ResultActions r) throws Exception {
        return UUID.fromString(json.readTree(r.andReturn().getResponse().getContentAsString()).get("id").asText());
    }

    @Test
    void anInvitedUserSetsAPasswordThroughTheEmailedLinkExactlyOnce() throws Exception {
        String email = "yeni-" + UUID.randomUUID() + "@example.com";
        invite(email.toUpperCase(), AdminRole.SUPPORT).andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value(email)).andExpect(jsonPath("$.invited").value(true)).andExpect(jsonPath("$.role").value("SUPPORT"));

        login(email, PASSWORD).andExpect(status().isUnauthorized()); // şifre belirlenene kadar giriş yok
        String token = tokenMailedTo(email);
        assertThat(jdbc.queryForObject("select count(*) from admin_tokens where token_hash = ?", Integer.class, token)).isZero(); // düz token saklanmaz

        setPassword(token, "kisa").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        setPassword(token, "ç".repeat(40)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));
        setPassword(token, PASSWORD).andExpect(status().isNoContent());
        setPassword(token, PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        sessionOf(email, PASSWORD);
        mvc.perform(get(USERS).with(user(owner))).andExpect(jsonPath("$[?(@.email=='" + email + "')].invited").value(false));
        setPassword("x".repeat(43), PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        setPassword("kisa", PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void invitesAreValidatedAndEmailsAreUnique() throws Exception {
        AdminUser existing = account(AdminRole.SUPPORT);
        invite(existing.getEmail().toUpperCase(), AdminRole.SUPPORT).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADMIN_EMAIL_TAKEN"));
        invite("bozuk-adres", AdminRole.SUPPORT).andExpect(status().isBadRequest());
        invite("türkçe@example.com", AdminRole.SUPPORT).andExpect(status().isBadRequest());
    }

    @Test
    void anExpiredLinkCannotBeUsedAndANewLinkVoidsTheOldOne() throws Exception {
        String email = "yeni-" + UUID.randomUUID() + "@example.com";
        UUID id = idOf(invite(email, AdminRole.SUPPORT).andExpect(status().isCreated()));
        String first = tokenMailedTo(email);

        jdbc.update("update admin_tokens set created_at = now() - interval '5 minutes' where admin_user_id = ?", id);
        mail.sent.clear();
        sendLink(id).andExpect(status().isNoContent());
        String second = tokenMailedTo(email);
        setPassword(first, PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));

        jdbc.update("update admin_tokens set expires_at = now() - interval '1 minute' where admin_user_id = ?", id);
        setPassword(second, PASSWORD).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void linksCannotBeRequestedMoreOftenThanOncePerMinute() throws Exception {
        AdminUser target = account(AdminRole.SUPPORT);
        sendLink(target.getId()).andExpect(status().isNoContent());
        sendLink(target.getId()).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("LINK_TOO_SOON"));
        sendLink(UUID.randomUUID()).andExpect(status().isNotFound());
    }

    @Test
    void aResetLinkChangesThePasswordAndEndsAllSessions() throws Exception {
        AdminUser target = account(AdminRole.SUPPORT);
        Cookie old = sessionOf(target.getEmail(), PASSWORD);
        ordersWith(old).andExpect(status().isOk());

        sendLink(target.getId()).andExpect(status().isNoContent());
        String token = tokenMailedTo(target.getEmail());
        String fresh = "tamamen-yeni-parola-2026";
        setPassword(token, fresh).andExpect(status().isNoContent());

        ordersWith(old).andExpect(status().isUnauthorized());
        login(target.getEmail(), PASSWORD).andExpect(status().isUnauthorized());
        ordersWith(sessionOf(target.getEmail(), fresh)).andExpect(status().isOk());
    }

    @Test
    void changingTheRoleOrDeactivatingEndsTheTargetsSessions() throws Exception {
        AdminUser a = account(AdminRole.SUPPORT);
        Cookie session = sessionOf(a.getEmail(), PASSWORD);
        ordersWith(session).andExpect(status().isOk());
        update(a.getId(), AdminRole.CATALOG_MANAGER, true).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("CATALOG_MANAGER"));
        ordersWith(session).andExpect(status().isUnauthorized());

        AdminUser b = account(AdminRole.SUPPORT);
        Cookie bSession = sessionOf(b.getEmail(), PASSWORD);
        update(b.getId(), AdminRole.SUPPORT, false).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        ordersWith(bSession).andExpect(status().isUnauthorized());
        login(b.getEmail(), PASSWORD).andExpect(status().isUnauthorized()); // pasif hesap giremez
        sendLink(b.getId()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADMIN_NOT_ACTIVE"));
    }

    @Test
    void aCustomerSessionWithTheSameEmailSurvivesAnAdminSessionRevocation() throws Exception {
        AdminUser a = account(AdminRole.SUPPORT);
        MvcResult reg = mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}""".formatted(a.getEmail())))
            .andExpect(status().isCreated()).andReturn();
        Cookie customer = reg.getResponse().getCookie("CUSTOMER_SESSION");
        Cookie admin = sessionOf(a.getEmail(), PASSWORD);

        update(a.getId(), AdminRole.CATALOG_MANAGER, true).andExpect(status().isOk());
        ordersWith(admin).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").cookie(customer)).andExpect(status().isOk());
    }

    @Test
    void youCannotChangeYourselfAndTheLastActiveOwnerIsProtected() throws Exception {
        update(owner.getId(), AdminRole.SUPPORT, true).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SELF_CHANGE"));
        update(owner.getId(), AdminRole.OWNER, false).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SELF_CHANGE"));
        update(owner.getId(), AdminRole.OWNER, true).andExpect(status().isOk()); // değişiklik yok: zararsız

        // Ortak test veritabanında başka Sahipler olabilir: yalnızca iki Sahip kalacak şekilde ayarla
        jdbc.update("update admin_users set role = 'SUPPORT' where role = 'OWNER' and id <> ?", owner.getId());
        AdminUser second = account(AdminRole.OWNER);
        update(second.getId(), AdminRole.SUPPORT, true).andExpect(status().isOk());   // ilk Sahip kalıyor: serbest
        AdminUser third = account(AdminRole.OWNER);
        jdbc.update("update admin_users set role = 'SUPPORT' where id = ?", owner.getId()); // owner artık Sahip değil: third son Sahip
        update(third.getId(), AdminRole.SUPPORT, true).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_OWNER"));
        update(third.getId(), AdminRole.OWNER, false).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_OWNER"));
    }

    @Test
    void ownChangePasswordNeedsTheCurrentOneAndKeepsOnlyTheCurrentSession() throws Exception {
        AdminUser a = account(AdminRole.SUPPORT);
        Cookie current = sessionOf(a.getEmail(), PASSWORD);
        Cookie other = sessionOf(a.getEmail(), PASSWORD);
        String body = "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}";

        mvc.perform(post("/api/v1/admin/auth/change-password").cookie(current).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body.formatted("yanlis-mevcut-parola", "yeni-parola-yeterince-uzun"))).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        mvc.perform(post("/api/v1/admin/auth/change-password").cookie(current).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(body.formatted(PASSWORD, "kisa"))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        mvc.perform(post("/api/v1/admin/auth/change-password").contentType(MediaType.APPLICATION_JSON).with(csrf())
            .content(body.formatted(PASSWORD, "yeni-parola-yeterince-uzun"))).andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/admin/auth/change-password").cookie(current).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(body.formatted(PASSWORD, "yeni-parola-yeterince-uzun"))).andExpect(status().isNoContent());
        ordersWith(current).andExpect(status().isOk());
        ordersWith(other).andExpect(status().isUnauthorized());
        login(a.getEmail(), PASSWORD).andExpect(status().isUnauthorized());
        sessionOf(a.getEmail(), "yeni-parola-yeterince-uzun");
    }

    @Test
    void onlyOwnersManageAccountsAndAVeryLongLoginPasswordIsAnOrdinaryFailure() throws Exception {
        for (AdminRole role : new AdminRole[] {AdminRole.ORDER_MANAGER, AdminRole.SUPPORT, AdminRole.CATALOG_MANAGER}) {
            AdminPrincipal p = AdminPrincipal.from(account(role));
            mvc.perform(get(USERS).with(user(p))).andExpect(status().isForbidden());
            mvc.perform(post(USERS + "/" + UUID.randomUUID() + "/send-link").with(user(p)).with(csrf())).andExpect(status().isForbidden());
        }
        mvc.perform(get(USERS)).andExpect(status().isUnauthorized());
        mvc.perform(get(USERS).with(user(owner))).andExpect(status().isOk());
        mvc.perform(post(USERS).with(user(owner)).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden()); // CSRF yok

        AdminUser a = account(AdminRole.SUPPORT);
        login(a.getEmail(), "p".repeat(150)).andExpect(status().isBadRequest());
        login(a.getEmail(), "ç".repeat(60)).andExpect(status().isUnauthorized());
    }
}
