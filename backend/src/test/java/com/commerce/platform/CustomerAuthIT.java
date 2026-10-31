package com.commerce.platform;

import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class CustomerAuthIT {

    private static final String PASSWORD = "uzun-bir-parola-123";
    private static final String TERMS = "draft-1"; // application.yml varsayılanı

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;

    String email;

    @BeforeEach
    void setUp() {
        email = "c-" + UUID.randomUUID() + "@example.com";
    }

    private String registerBody(String em, String pw, boolean accepted, String terms, boolean marketing) {
        return """
            {"email":"%s","password":"%s","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":%s,"termsVersion":"%s","marketingConsent":%s}
            """.formatted(em, pw, accepted, terms, marketing);
    }

    private ResultActions register(String body) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions login(String em, String pw) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + em + "\",\"password\":\"" + pw + "\"}"));
    }

    private Cookie registerOk() throws Exception {
        MvcResult r = register(registerBody(email, PASSWORD, true, TERMS, false)).andExpect(status().isCreated()).andReturn();
        Cookie c = r.getResponse().getCookie("CUSTOMER_SESSION");
        assertThat(c).as("CUSTOMER_SESSION çerezi").isNotNull();
        return c;
    }

    @Test
    void registerLogsInAndMeWorks() throws Exception {
        Cookie session = registerOk();
        assertThat(session.isHttpOnly()).isTrue();
        mvc.perform(get("/api/v1/me").cookie(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.firstName").value("Ayşe"))
            .andExpect(jsonPath("$.emailVerified").value(false));
    }

    @Test
    void consentsAreRecorded() throws Exception {
        register(registerBody(email, PASSWORD, true, TERMS, true)).andExpect(status().isCreated());
        Integer terms = jdbc.queryForObject("""
            select count(*) from customer_consents cc join customers c on c.id = cc.customer_id
             where c.email = ? and cc.consent_type = 'TERMS' and cc.granted and cc.document_version = ?""",
            Integer.class, email, TERMS);
        Integer marketing = jdbc.queryForObject("""
            select count(*) from customer_consents cc join customers c on c.id = cc.customer_id
             where c.email = ? and cc.consent_type = 'MARKETING_EMAIL' and cc.granted""", Integer.class, email);
        assertThat(terms).isEqualTo(1);
        assertThat(marketing).isEqualTo(1);
    }

    @Test
    void marketingConsentDefaultsToNotGrantedWhenDeclined() throws Exception {
        register(registerBody(email, PASSWORD, true, TERMS, false)).andExpect(status().isCreated());
        Integer notGranted = jdbc.queryForObject("""
            select count(*) from customer_consents cc join customers c on c.id = cc.customer_id
             where c.email = ? and cc.consent_type = 'MARKETING_EMAIL' and not cc.granted""", Integer.class, email);
        assertThat(notGranted).isEqualTo(1);
    }

    @Test
    void duplicateEmailInAnyCaseIsRejected() throws Exception {
        registerOk();
        register(registerBody(email.toUpperCase(), PASSWORD, true, TERMS, false))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    }

    @Test
    void garbageSessionCookieIsIgnored() throws Exception {
        mvc.perform(get("/api/v1/me").cookie(new Cookie("CUSTOMER_SESSION", "AAAAAAAA")))
            .andExpect(status().isUnauthorized());
        register(registerBody(email, PASSWORD, true, TERMS, false)).andExpect(status().isCreated());
    }

    @Test
    void termsMustBeAcceptedAndVersionMustMatch() throws Exception {
        register(registerBody(email, PASSWORD, false, TERMS, false))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        register(registerBody(email, PASSWORD, true, "eski-surum", false))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TERMS_VERSION_MISMATCH"));
    }

    @Test
    void passwordRulesAreEnforced() throws Exception {
        register(registerBody(email, "kisa", true, TERMS, false)).andExpect(status().isBadRequest());
        // 40 adet "ş" = 40 karakter ama 80 bayt: bcrypt sınırını aşar
        register(registerBody(email, "ş".repeat(40), true, TERMS, false))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));
    }

    @Test
    void nonAsciiEmailIsRejected() throws Exception {
        register(registerBody("ayşe-" + UUID.randomUUID() + "@example.com", PASSWORD, true, TERMS, false))
            .andExpect(status().isBadRequest());
    }

    @Test
    void loginWorksCaseInsensitivelyAndWrongPasswordIs401() throws Exception {
        registerOk();
        login(email.toUpperCase(), PASSWORD).andExpect(status().isOk());
        login(email, "yanlis-parola-123").andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        login("yok-" + UUID.randomUUID() + "@example.com", PASSWORD).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void accountLocksAfterFiveFailures() throws Exception {
        registerOk();
        for (int i = 0; i < 5; i++) {
            login(email, "yanlis-parola-123").andExpect(status().isUnauthorized());
        }
        login(email, PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutEndsSession() throws Exception {
        Cookie session = registerOk();
        mvc.perform(post("/api/v1/auth/logout").with(csrf()).cookie(session)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/me").cookie(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void meWithoutLoginIs401AndWritesNeedCsrf() throws Exception {
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"a@b.co\",\"password\":\"x\"}")).andExpect(status().isForbidden());
    }

    @Test
    void customerAndAdminSessionsAreIsolated() throws Exception {
        Cookie customer = registerOk();

        String adminEmail = "adm-" + UUID.randomUUID() + "@example.com";
        adminUsers.save(new AdminUser(adminEmail, encoder.encode("admin-parola-12345"), AdminRole.OWNER));
        MvcResult adminLogin = mvc.perform(post("/api/v1/admin/auth/login").with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + adminEmail + "\",\"password\":\"admin-parola-12345\"}"))
            .andExpect(status().isOk()).andReturn();
        Cookie admin = adminLogin.getResponse().getCookie("ADMIN_SESSION");
        assertThat(admin).isNotNull();

        // Çerez adı kasıtlı olarak taşınsa bile yetki ayrımı korunur (savunma derinliği):
        mvc.perform(get("/api/v1/admin/auth/me").cookie(new Cookie("ADMIN_SESSION", customer.getValue())))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/me").cookie(new Cookie("CUSTOMER_SESSION", admin.getValue())))
            .andExpect(status().isForbidden());
        // Doğru çerezler kendi tarafında çalışır:
        mvc.perform(get("/api/v1/admin/auth/me").cookie(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me").cookie(customer)).andExpect(status().isOk());
    }
}
