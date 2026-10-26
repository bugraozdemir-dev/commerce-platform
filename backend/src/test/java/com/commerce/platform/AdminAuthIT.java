package com.commerce.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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

    private MockHttpSession loginOk() throws Exception {
        MvcResult r = mvc.perform(loginRequest(email, PASSWORD)).andExpect(status().isOk()).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    private int auditCount(String action) {
        return jdbc.queryForObject(
            "select count(*) from admin_audit_log where action = ? and details->>'email' = ?",
            Integer.class, action, email);
    }

    @Test
    void loginThenMeWorksAndIsAudited() throws Exception {
        MockHttpSession session = loginOk();
        mvc.perform(get("/api/v1/admin/auth/me").session(session))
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
        MockHttpSession session = loginOk();
        mvc.perform(post("/api/v1/admin/auth/logout").with(csrf()).session(session))
            .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/admin/auth/me").session(session)).andExpect(status().isUnauthorized());
        assertThat(auditCount("ADMIN_LOGOUT")).isEqualTo(1);
    }
}
