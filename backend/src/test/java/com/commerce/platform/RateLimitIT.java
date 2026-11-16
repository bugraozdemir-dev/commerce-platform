package com.commerce.platform;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"app.ratelimit.enabled=true", "app.ratelimit.trust-forwarded-for=true"})
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class RateLimitIT {

    @Autowired MockMvc mvc;

    private int forgot(String clientIp) throws Exception {
        var request = post("/api/v1/auth/forgot-password").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"x@example.com\"}");
        if (clientIp != null) {
            request.header("X-Forwarded-For", clientIp);
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    @Test
    void theEleventhRecoveryRequestFromOneAddressIsRejectedWhileOthersAreUnaffected() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(forgot("10.9.0.1")).as("istek " + (i + 1)).isNotEqualTo(429);
        }
        mvc.perform(post("/api/v1/auth/forgot-password").with(csrf()).header("X-Forwarded-For", "10.9.0.1")
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"x@example.com\"}"))
            .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"))
            .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        assertThat(forgot("10.9.0.2")).isNotEqualTo(429); // başka adres etkilenmez
    }

    @Test
    void thePrimaryClientAddressIsTheFirstForwardedValueAndSpoofedTailsDoNotHelp() throws Exception {
        for (int i = 0; i < 10; i++) {
            forgot("10.9.1.1, 172.18.0.5");
        }
        // Vekil istemci adresini başa koyar; sondaki değerleri değiştirmek aynı istemciyi başka biri yapmaz.
        assertThat(forgot("10.9.1.1, 203.0.113.7")).isEqualTo(429);
    }

    @Test
    void requestsWithoutAForwardedHeaderAreServerToServerCallsAndAreNeverLimited() throws Exception {
        for (int i = 0; i < 15; i++) {
            assertThat(forgot(null)).as("istek " + (i + 1)).isNotEqualTo(429);
        }
    }

    @Test
    void couponProbingIsLimitedMuchMoreTightlyThanPlainQuotes() throws Exception {
        for (int i = 0; i < 15; i++) {
            int s = mvc.perform(get("/api/v1/checkout/quote?coupon=DENEME" + i).header("X-Forwarded-For", "10.9.2.1")).andReturn().getResponse().getStatus();
            assertThat(s).as("kupon denemesi " + (i + 1)).isNotEqualTo(429);
        }
        mvc.perform(get("/api/v1/checkout/quote?coupon=DENEME99").header("X-Forwarded-For", "10.9.2.1")).andExpect(status().isTooManyRequests());
        // Kuponsuz teklif aynı adresten hâlâ çalışır (farklı kural).
        assertThat(mvc.perform(get("/api/v1/checkout/quote").header("X-Forwarded-For", "10.9.2.1")).andReturn().getResponse().getStatus()).isNotEqualTo(429);
    }

    @Test
    void webhooksAreExemptAndNonApiPathsAreIgnored() throws Exception {
        for (int i = 0; i < 700; i++) {
            int s = mvc.perform(post("/api/v1/payments/webhooks/sandbox").header("X-Forwarded-For", "10.9.3.1")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn().getResponse().getStatus();
            if (s == 429) {
                throw new AssertionError("webhook sınırlandı (istek " + (i + 1) + ")");
            }
        }
        assertThat(mvc.perform(get("/actuator/health").header("X-Forwarded-For", "10.9.3.1")).andReturn().getResponse().getStatus()).isNotEqualTo(429);
    }
}
