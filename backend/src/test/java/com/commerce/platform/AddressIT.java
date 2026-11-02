package com.commerce.platform;

import com.commerce.platform.identity.api.AddressRequest;
import com.commerce.platform.identity.application.CustomerAddressService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class AddressIT {

    private static final String ADDRESSES = "/api/v1/me/addresses";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired CustomerAddressService addressService;

    record Account(UUID id, Cookie session) {}

    Account me;

    @BeforeEach
    void setUp() throws Exception {
        me = registerCustomer();
    }

    private Account registerCustomer() throws Exception {
        String body = """
            {"email":"a-%s@example.com","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}
            """.formatted(UUID.randomUUID());
        MvcResult r = mvc.perform(post("/api/v1/auth/register").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        JsonNode node = json.readTree(r.getResponse().getContentAsString());
        return new Account(UUID.fromString(node.get("id").asText()), r.getResponse().getCookie("CUSTOMER_SESSION"));
    }

    private String body(String label, String phone, boolean makeDefault) {
        return """
            {"label":"%s","recipientName":"Ayşe Yılmaz","phone":"%s","province":"İstanbul","district":"Kadıköy",
             "neighborhood":"Caferağa","addressLine":"Moda Cad. No:1 D:2","postalCode":"34710","makeDefault":%s}
            """.formatted(label, phone, makeDefault);
    }

    private ResultActions create(Account who, String body) throws Exception {
        return mvc.perform(post(ADDRESSES).with(csrf()).cookie(who.session()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String createOk(Account who, String label, boolean makeDefault) throws Exception {
        String res = create(who, body(label, "0532 123 45 67", makeDefault)).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return json.readTree(res).get("id").asText();
    }

    private String defaultLabel(UUID customerId) {
        return jdbc.queryForObject("select label from customer_addresses where customer_id = ? and is_default",
            String.class, customerId);
    }

    private int defaultCount(UUID customerId) {
        return jdbc.queryForObject("select count(*) from customer_addresses where customer_id = ? and is_default",
            Integer.class, customerId);
    }

    @Test
    void firstAddressIsDefaultAndPhoneIsNormalized() throws Exception {
        create(me, body("Ev", "0532 123 45 67", false)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.defaultAddress").value(true))
            .andExpect(jsonPath("$.phone").value("+905321234567"));
    }

    @Test
    void invalidPhoneAndPostalCodeAreRejected() throws Exception {
        create(me, body("Ev", "12345", false)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_PHONE"));
        create(me, body("Ev", "0532 123 45 67", false).replace("34710", "123")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void makeDefaultSwitchesTheDefault() throws Exception {
        createOk(me, "Ev", false);
        createOk(me, "İş", true);
        assertThat(defaultCount(me.id())).isEqualTo(1);
        assertThat(defaultLabel(me.id())).isEqualTo("İş");
        mvc.perform(get(ADDRESSES).cookie(me.session())).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].label").value("İş"))
            .andExpect(jsonPath("$[0].defaultAddress").value(true));
    }

    @Test
    void setDefaultEndpointWorks() throws Exception {
        String home = createOk(me, "Ev", false);
        createOk(me, "İş", true);
        mvc.perform(post(ADDRESSES + "/" + home + "/default").with(csrf()).cookie(me.session()))
            .andExpect(status().isNoContent());
        assertThat(defaultLabel(me.id())).isEqualTo("Ev");
        assertThat(defaultCount(me.id())).isEqualTo(1);
    }

    @Test
    void deletingTheDefaultPromotesAnotherAddress() throws Exception {
        String home = createOk(me, "Ev", false);
        createOk(me, "İş", false);
        mvc.perform(delete(ADDRESSES + "/" + home).with(csrf()).cookie(me.session())).andExpect(status().isNoContent());
        assertThat(defaultLabel(me.id())).isEqualTo("İş");
    }

    @Test
    void deletingTheOnlyAddressLeavesNoDefaultAndNoError() throws Exception {
        String only = createOk(me, "Ev", false);
        mvc.perform(delete(ADDRESSES + "/" + only).with(csrf()).cookie(me.session())).andExpect(status().isNoContent());
        assertThat(defaultCount(me.id())).isZero();
    }

    @Test
    void updateChangesFieldsAndKeepsExactlyOneDefault() throws Exception {
        String id = createOk(me, "Ev", false);
        createOk(me, "İş", false);
        mvc.perform(put(ADDRESSES + "/" + id).with(csrf()).cookie(me.session()).contentType(MediaType.APPLICATION_JSON)
                .content(body("Ev (yeni)", "5329998877", true)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.label").value("Ev (yeni)"))
            .andExpect(jsonPath("$.phone").value("+905329998877"))
            .andExpect(jsonPath("$.defaultAddress").value(true));
        assertThat(defaultCount(me.id())).isEqualTo(1);
    }

    @Test
    void addressLimitIsEnforced() throws Exception {
        for (int i = 0; i < 10; i++) {
            createOk(me, "Adres " + i, false);
        }
        create(me, body("Fazla", "0532 123 45 67", false)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ADDRESS_LIMIT"));
    }

    @Test
    void otherCustomersCannotSeeOrTouchMyAddress() throws Exception {
        String id = createOk(me, "Ev", false);
        Account stranger = registerCustomer();

        mvc.perform(put(ADDRESSES + "/" + id).with(csrf()).cookie(stranger.session()).contentType(MediaType.APPLICATION_JSON)
            .content(body("Ele geçirildi", "0532 123 45 67", false))).andExpect(status().isNotFound());
        mvc.perform(delete(ADDRESSES + "/" + id).with(csrf()).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(post(ADDRESSES + "/" + id + "/default").with(csrf()).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get(ADDRESSES).cookie(stranger.session())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));

        assertThat(jdbc.queryForObject("select label from customer_addresses where id = ?", String.class, UUID.fromString(id)))
            .isEqualTo("Ev");
    }

    @Test
    void anonymousIsRejected() throws Exception {
        mvc.perform(get(ADDRESSES)).andExpect(status().isUnauthorized());
    }

    @Test
    void databaseAllowsOnlyOneDefaultPerCustomer() {
        String insert = """
            insert into customer_addresses (id, customer_id, label, recipient_name, phone, province, district, address_line, is_default)
            values (?, ?, 'x', 'x', '+905321234567', 'x', 'x', 'x', true)""";
        jdbc.update(insert, UUID.randomUUID(), me.id());
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), me.id()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void concurrentCreatesKeepExactlyOneDefault() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int n = i;
            futures.add(pool.submit(() -> {
                start.await();
                return addressService.create(me.id(), new AddressRequest("Adres " + n, "Ayşe Yılmaz", "05321234567",
                    "İstanbul", "Kadıköy", null, "Adres satırı", null, true));
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get(); // hata varsa testi düşürür
        }
        pool.shutdown();

        assertThat(defaultCount(me.id())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from customer_addresses where customer_id = ?", Integer.class, me.id()))
            .isEqualTo(threads);
    }
}
