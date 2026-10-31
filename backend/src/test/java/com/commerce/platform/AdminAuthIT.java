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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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
class AdminAuthIT {

    private static final String LOGIN = "/api/v1/admin/auth/login";
    private static final String PASSWORD = "correct-horse-battery";

    @Autowired MockMvc mvc;
    @Autowired AdminUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;

    String email;

    @BeforeEach
    void setUp() {
        email = "owner-" + UUID.randomUUID() + "@example.com";
        users.save(new AdminUser(email, encoder.encode(PASSWORD), AdminRole.OWNER));
    }

    private MockHttpServletRequestBuilder loginRequest(String em, String pw) {
        return post(LOGIN).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + em + "\",\"password\":\"" + pw + "\"}");
    }

    private Cookie loginOk() throws Exception {
        MvcResult r = mvc.perform(loginRequest(email, PASSWORD)).andExpect(status().isOk()).andReturn();
        Cookie cookie = r.getResponse().getCookie("ADMIN_SESSION");
        assertThat(cookie).as("ADMIN_SESSION çerezi").isNotNull();
        return cookie;
    }

    private int auditCount(String action) {
        return jdbc.queryForObject(
            "select count(*) from admin_audit_log where action = ? and details->>'email' = ?",
            Integer.class, action, email);
    }

    @Test
    void loginThenMeWorksAndIsAudited() throws Exception {
        Cookie session = loginOk();
        mvc.perform(get("/api/v1/admin/auth/me").cookie(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value(email))
            .andExpect(jsonPath("$.role").value("OWNER"));
        assertThat(auditCount("ADMIN_LOGIN_SUCCEEDED")).isEqualTo(1);
    }

    @Test
    void wrongPasswordReturns401AndIsAudited() throws Exception {
        mvc.perform(loginRequest(email, "wrong-password-123"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertThat(auditCount("ADMIN_LOGIN_FAILED")).isEqualTo(1);
    }

    @Test
    void unknownUserGetsSameResponseAsWrongPassword() throws Exception {
        mvc.perform(loginRequest("nobody-" + UUID.randomUUID() + "@example.com", PASSWORD))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void accountLocksAfterFiveFailures() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(loginRequest(email, "wrong-password-123")).andExpect(status().isUnauthorized());
        }
        // Doğru parola bile kilitliyken kabul edilmez ve aynı 401 döner.
        mvc.perform(loginRequest(email, PASSWORD)).andExpect(status().isUnauthorized());
    }

    @Test
    void meWithoutLoginIs401() throws Exception {
        mvc.perform(get("/api/v1/admin/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void postWithoutCsrfIsForbidden() throws Exception {
        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
            .andExpect(status().isForbidden());
    }

    @Test
    void invalidBodyReturns400WithFieldErrors() throws Exception {
        mvc.perform(loginRequest("not-an-email", ""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void logoutInvalidatesSession() throws Exception {
        Cookie session = loginOk();
        mvc.perform(post("/api/v1/admin/auth/logout").with(csrf()).cookie(session))
            .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/admin/auth/me").cookie(session)).andExpect(status().isUnauthorized());
        assertThat(auditCount("ADMIN_LOGOUT")).isEqualTo(1);
    }

    @Test
    void sessionIsStoredInDatabaseWithHttpOnlyCookie() throws Exception {
        Cookie cookie = loginOk();
        assertThat(cookie.isHttpOnly()).isTrue();
        Integer sessions = jdbc.queryForObject("select count(*) from spring_session", Integer.class);
        assertThat(sessions).isGreaterThanOrEqualTo(1);
    }

    @Test
    void garbageSessionCookieIsIgnoredNotAnError() throws Exception {
        // "AAAAAAAA" base64 olarak çözülünce sıfır baytları verir (eski/bozuk çerezi taklit eder)
        Cookie garbage = new Cookie("ADMIN_SESSION", "AAAAAAAA");
        mvc.perform(get("/api/v1/admin/auth/me").cookie(garbage)).andExpect(status().isUnauthorized());
        // Bozuk bir çerez, geçerli bir girişi engellememeli:
        mvc.perform(loginRequest(email, PASSWORD).cookie(garbage)).andExpect(status().isOk());
    }
}
