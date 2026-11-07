package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.fulfillment.ShippingQuotes;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class ShippingMethodIT {

    private static final String URL = "/api/v1/admin/shipping-methods";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;
    @Autowired ShippingQuotes quotes;

    AdminPrincipal owner;
    String s;

    @BeforeEach
    void setUp() {
        owner = admin(AdminRole.OWNER);
        s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private AdminPrincipal admin(AdminRole role) {
        return AdminPrincipal.from(adminUsers.save(new AdminUser("s-" + UUID.randomUUID() + "@example.com",
            encoder.encode("not-used-password-1"), role)));
    }

    private String body(String code, String carrier, long fee, String threshold, int minDays, int maxDays, int sort, boolean active) {
        return """
            {"code":"%s","name":"%s Standart","carrierCode":"%s","baseFeeMinor":%d,"freeThresholdMinor":%s,
             "taxRatePercent":20,"estimatedDaysMin":%d,"estimatedDaysMax":%d,"sortOrder":%d,"active":%s}
            """.formatted(code, carrier, carrier, fee, threshold, minDays, maxDays, sort, active);
    }

    private ResultActions create(AdminPrincipal who, String body) throws Exception {
        return mvc.perform(post(URL).with(user(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ShippingQuotes.ShippingOption option(long subtotal, String code) {
        return quotes.optionsFor(subtotal).stream().filter(o -> o.code().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void createsMethodsLinkedToCarriers() throws Exception {
        create(owner, body("ARAS_" + s, "ARAS", 5990, "50000", 1, 3, 10, true)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.carrierCode").value("ARAS"))
            .andExpect(jsonPath("$.baseFeeMinor").value(5990))
            .andExpect(jsonPath("$.freeThresholdMinor").value(50000));
        create(owner, body("YK_" + s, "YURTICI", 6990, "null", 2, 4, 20, true)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.freeThresholdMinor").doesNotExist());
    }

    @Test
    void duplicateCodeAndInvalidInputAreRejected() throws Exception {
        create(owner, body("DUP_" + s, "ARAS", 5990, "null", 1, 3, 0, true)).andExpect(status().isCreated());
        create(owner, body("DUP_" + s, "ARAS", 5990, "null", 1, 3, 0, true)).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SHIPPING_CODE_TAKEN"));
        create(owner, body("NEG_" + s, "ARAS", -1, "null", 1, 3, 0, true)).andExpect(status().isBadRequest());
        create(owner, body("THR_" + s, "ARAS", 5990, "0", 1, 3, 0, true)).andExpect(status().isBadRequest());
        create(owner, body("kucuk", "ARAS", 5990, "null", 1, 3, 0, true)).andExpect(status().isBadRequest());
        create(owner, body("DAY_" + s, "ARAS", 5990, "null", 5, 2, 0, true)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_DELIVERY_DAYS"));
    }

    @Test
    void feeAndAmountToFreeFollowTheSubtotal() throws Exception {
        create(owner, body("QA_" + s, "ARAS", 5990, "50000", 1, 3, 0, true)).andExpect(status().isCreated());

        var below = option(30000, "QA_" + s);
        assertThat(below.feeMinor()).isEqualTo(5990);
        assertThat(below.free()).isFalse();
        assertThat(below.amountToFreeMinor()).isEqualTo(20000L);

        var at = option(50000, "QA_" + s);
        assertThat(at.feeMinor()).isZero();
        assertThat(at.free()).isTrue();
        assertThat(at.amountToFreeMinor()).isNull();
        assertThat(at.baseFeeMinor()).isEqualTo(5990);
    }

    @Test
    void inactiveMethodsAreNotOfferedAndOrderingFollowsSortOrder() throws Exception {
        create(owner, body("B2_" + s, "ARAS", 5990, "null", 1, 3, 2, true)).andExpect(status().isCreated());
        create(owner, body("B1_" + s, "YURTICI", 9990, "null", 1, 3, 1, true)).andExpect(status().isCreated());
        create(owner, body("OFF_" + s, "MNG", 1000, "null", 1, 3, 0, false)).andExpect(status().isCreated());

        List<String> codes = quotes.optionsFor(1000).stream().map(ShippingQuotes.ShippingOption::code).toList();
        assertThat(codes).doesNotContain("OFF_" + s).contains("B1_" + s, "B2_" + s);
        assertThat(codes.indexOf("B1_" + s)).isLessThan(codes.indexOf("B2_" + s));
    }

    @Test
    void updateKeepsCodeAndWritesAudit() throws Exception {
        String res = create(owner, body("UPD_" + s, "ARAS", 5990, "null", 1, 3, 0, true)).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        String id = json.readTree(res).get("id").asText();

        mvc.perform(put(URL + "/" + id).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(body("DEGISTI", "ARAS", 6990, "60000", 1, 3, 0, true)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value("UPD_" + s))
            .andExpect(jsonPath("$.baseFeeMinor").value(6990));
        assertThat(jdbc.queryForObject("select count(*) from admin_audit_log where action = 'SHIPPING_METHOD_UPDATED' and resource_id = ?",
            Integer.class, id)).isEqualTo(1);
        mvc.perform(put(URL + "/" + UUID.randomUUID()).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(body("XX", "ARAS", 1, "null", 1, 3, 0, true))).andExpect(status().isNotFound());
    }

    @Test
    void rolesAreEnforced() throws Exception {
        create(admin(AdminRole.ORDER_MANAGER), body("OM_" + s, "ARAS", 5990, "null", 1, 3, 0, true)).andExpect(status().isCreated());
        create(admin(AdminRole.SUPPORT), body("SP_" + s, "ARAS", 5990, "null", 1, 3, 0, true)).andExpect(status().isForbidden());
        create(admin(AdminRole.CATALOG_MANAGER), body("CM_" + s, "ARAS", 5990, "null", 1, 3, 0, true)).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    private String bodyFlags(String code, long fee, int sort, boolean active, boolean def) {
        return """
            {"code":"%s","name":"%s","carrierCode":"ARAS","baseFeeMinor":%d,"freeThresholdMinor":null,
             "taxRatePercent":20,"estimatedDaysMin":1,"estimatedDaysMax":3,"sortOrder":%d,"active":%s,"defaultMethod":%s}
            """.formatted(code, code, fee, sort, active, def);
    }

    @Test
    void onlyOneDefaultAtATimeAndDefaultMustBeActive() throws Exception {
        create(owner, bodyFlags("DA_" + s, 5990, 1, true, true)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.defaultMethod").value(true));
        create(owner, bodyFlags("DB_" + s, 6990, 2, true, true)).andExpect(status().isCreated());
        assertThat(jdbc.queryForList("select code from shipping_methods where is_default", String.class))
            .containsExactly("DB_" + s);
        create(owner, bodyFlags("DC_" + s, 1000, 3, false, true)).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INACTIVE_DEFAULT"));
    }

    @Test
    void preselectionPrefersTheDefaultFlagThenTheCheapest() throws Exception {
        jdbc.update("update shipping_methods set is_default = false, is_active = false");
        create(owner, bodyFlags("PA_" + s, 6990, 1, true, false)).andExpect(status().isCreated());
        create(owner, bodyFlags("PB_" + s, 5990, 2, true, false)).andExpect(status().isCreated());
        assertThat(quotes.preselect(quotes.optionsFor(1000)).orElseThrow().code()).isEqualTo("PB_" + s); // varsayılan yok: en ucuz

        String res = create(owner, bodyFlags("PC_" + s, 9990, 3, true, true)).andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        assertThat(quotes.preselect(quotes.optionsFor(1000)).orElseThrow().code()).isEqualTo("PC_" + s); // bayrak pahalı olsa da kazanır

        String id = json.readTree(res).get("id").asText();
        mvc.perform(put(URL + "/" + id).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content(bodyFlags("PC_" + s, 9990, 3, true, false))).andExpect(status().isOk());
        assertThat(quotes.preselect(quotes.optionsFor(1000)).orElseThrow().code()).isEqualTo("PB_" + s); // bayrak kalkınca yine en ucuz
    }
}
