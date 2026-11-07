package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.catalog.domain.Product;
import com.commerce.platform.catalog.domain.ProductRepository;
import com.commerce.platform.catalog.domain.ProductVariant;
import com.commerce.platform.catalog.domain.ProductVariantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class PromotionAdminIT {

    private static final String URL = "/api/v1/admin/promotions";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;

    AdminPrincipal owner;
    String s;

    @BeforeEach
    void setUp() {
        clean();
        owner = admin(AdminRole.OWNER);
        s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    @AfterEach
    void tearDown() {
        clean(); // test veritabanı diğer test sınıflarıyla paylaşılır; kampanya kalıntısı onların fiyatlarını etkilemesin
    }

    private void clean() {
        jdbc.update("delete from promotion_redemptions");
        jdbc.update("delete from promotion_targets");
        jdbc.update("delete from promotion_groups");
        jdbc.update("delete from promotions");
    }

    private AdminPrincipal admin(AdminRole role) {
        return AdminPrincipal.from(adminUsers.save(new AdminUser("pa-" + UUID.randomUUID() + "@example.com",
            encoder.encode("not-used-password-1"), role)));
    }

    private ResultActions create(AdminPrincipal who, String body) throws Exception {
        return mvc.perform(post(URL).with(user(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(AdminPrincipal who, String id, String body) throws Exception {
        return mvc.perform(put(URL + "/" + id).with(user(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String percentBody(String name, String coupon, String percent) {
        return """
            {"name":"%s","couponCode":%s,"active":true,"priority":0,"stackable":false,"effectType":"PERCENT","percent":%s}
            """.formatted(name, coupon == null ? "null" : "\"" + coupon + "\"", percent);
    }

    private String idOf(ResultActions created) throws Exception {
        return json.readTree(created.andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private UUID variantId() {
        String v = UUID.randomUUID().toString().substring(0, 8);
        Product p = products.save(new Product("Kampanya Ürünü " + v, "kampanya-" + v, null, null));
        return variants.save(new ProductVariant(p.getId(), "PR-" + v, "Varyant", Map.of(), 1000, null,
            new BigDecimal("20"), null, null)).getId();
    }

    @Test
    void createsAPercentPromotionAndReadsItBack() throws Exception {
        String id = idOf(create(owner, percentBody("Yaz " + s, "yaz" + s.toLowerCase(), "25")).andExpect(status().isCreated())
            .andExpect(jsonPath("$.couponCode").value("YAZ" + s))   // büyük harfe çevrilir
            .andExpect(jsonPath("$.percent").value(25.0))
            .andExpect(jsonPath("$.state").value("ACTIVE"))
            .andExpect(jsonPath("$.usageCount").value(0))
            .andExpect(jsonPath("$.groupCodes.length()").value(0)));

        mvc.perform(get(URL + "/" + id).with(user(owner))).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Yaz " + s));
        mvc.perform(get(URL).with(user(owner))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        assertThat(jdbc.queryForObject("select percent_bps from promotions where id = ?", Integer.class, UUID.fromString(id))).isEqualTo(2500);
    }

    @Test
    void createsAnAmountPromotionWithGroupTargetsAndLimits() throws Exception {
        UUID variant = variantId();
        String body = """
            {"name":"Öğrenci %s","couponCode":null,"active":true,"priority":5,"stackable":true,"effectType":"AMOUNT","amountMinor":5000,
             "maxDiscountMinor":4000,"minSubtotalMinor":10000,"usageLimitTotal":100,"usageLimitPerCustomer":2,
             "groupCodes":["student"],"targets":[{"type":"VARIANT","id":"%s"}]}
            """.formatted(s, variant);
        create(owner, body).andExpect(status().isCreated())
            .andExpect(jsonPath("$.effectType").value("AMOUNT"))
            .andExpect(jsonPath("$.amountMinor").value(5000))
            .andExpect(jsonPath("$.percent").doesNotExist())
            .andExpect(jsonPath("$.groupCodes[0]").value("STUDENT"))
            .andExpect(jsonPath("$.targets[0].type").value("VARIANT"))
            .andExpect(jsonPath("$.targets[0].id").value(variant.toString()))
            .andExpect(jsonPath("$.stackable").value(true))
            .andExpect(jsonPath("$.usageLimitTotal").value(100))
            .andExpect(jsonPath("$.usageLimitPerCustomer").value(2));
    }

    @Test
    void couponCodesAreUniqueRegardlessOfCaseButAutomaticPromotionsNeverClash() throws Exception {
        create(owner, percentBody("A " + s, "kod" + s, "10")).andExpect(status().isCreated());
        create(owner, percentBody("B " + s, "KOD" + s, "10")).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("COUPON_CODE_TAKEN"));
        create(owner, percentBody("C " + s, null, "10")).andExpect(status().isCreated());
        create(owner, percentBody("D " + s, null, "10")).andExpect(status().isCreated());
    }

    @Test
    void effectWindowGroupAndTargetRulesAreValidated() throws Exception {
        String head = "{\"name\":\"x\",\"active\":true,\"priority\":0,\"stackable\":false,";
        create(owner, head + "\"effectType\":\"PERCENT\",\"percent\":10,\"amountMinor\":500}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_EFFECT"));
        create(owner, head + "\"effectType\":\"PERCENT\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_EFFECT"));
        create(owner, head + "\"effectType\":\"AMOUNT\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_EFFECT"));
        create(owner, head + "\"effectType\":\"AMOUNT\",\"amountMinor\":500,\"percent\":10}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_EFFECT"));
        create(owner, head + "\"effectType\":\"PERCENT\",\"percent\":10,\"startsAt\":\"2030-02-01T00:00:00Z\",\"endsAt\":\"2030-01-01T00:00:00Z\"}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_WINDOW"));

        for (String percent : new String[] {"0", "100.5", "10.555", "-5"}) {
            create(owner, percentBody("p", null, percent)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        create(owner, percentBody("p", "a b", "10")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        create(owner, percentBody("g", null, "10").replace("}", ",\"groupCodes\":[\"YOK_BOYLE_GRUP\"]}")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
        create(owner, percentBody("t", null, "10").replace("}", ",\"targets\":[{\"type\":\"VARIANT\",\"id\":\"" + UUID.randomUUID() + "\"}]}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TARGET_NOT_FOUND"));
        assertThat(jdbc.queryForObject("select count(*) from promotions", Integer.class)).isZero();
    }

    @Test
    void updateCanDeactivateButNeverChangesTheCouponCode() throws Exception {
        String id = idOf(create(owner, percentBody("U " + s, "upd" + s, "10")).andExpect(status().isCreated()));

        update(owner, id, percentBody("U " + s, "UPD" + s, "10").replace("\"active\":true", "\"active\":false"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("INACTIVE")).andExpect(jsonPath("$.active").value(false));
        update(owner, id, percentBody("U " + s, "baska" + s, "10")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("COUPON_CODE_IMMUTABLE"));
        update(owner, id, percentBody("U " + s, null, "10")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("COUPON_CODE_IMMUTABLE"));
        update(owner, UUID.randomUUID().toString(), percentBody("x", null, "10")).andExpect(status().isNotFound());
    }

    @Test
    void theStateReflectsTheDateWindow() throws Exception {
        create(owner, percentBody("S " + s, null, "10").replace("\"stackable\":false", "\"stackable\":false,\"startsAt\":\"2099-01-01T00:00:00Z\""))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.state").value("SCHEDULED"));
        create(owner, percentBody("E " + s, null, "10").replace("\"stackable\":false",
            "\"stackable\":false,\"startsAt\":\"2000-01-01T00:00:00Z\",\"endsAt\":\"2000-02-01T00:00:00Z\""))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.state").value("ENDED"));
    }

    @Test
    void rolesAreEnforced() throws Exception {
        create(admin(AdminRole.CATALOG_MANAGER), percentBody("K " + s, null, "10")).andExpect(status().isCreated());
        create(admin(AdminRole.SUPPORT), percentBody("L " + s, null, "10")).andExpect(status().isForbidden());
        create(admin(AdminRole.ORDER_MANAGER), percentBody("M " + s, null, "10")).andExpect(status().isForbidden());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void creatingAndUpdatingAreAudited() throws Exception {
        String id = idOf(create(owner, percentBody("Au " + s, "au" + s, "10")).andExpect(status().isCreated()));
        update(owner, id, percentBody("Au2 " + s, "au" + s, "15")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from admin_audit_log where action = 'PROMOTION_CREATED' and resource_id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from admin_audit_log where action = 'PROMOTION_UPDATED' and resource_id = ?", Integer.class, id)).isEqualTo(1);
    }

    @Test
    void theDatabaseRefusesInconsistentPromotions() {
        String insert = "insert into promotions (id, name, effect_type, percent_bps, amount_minor) values (?, 'x', ?, ?, ?)";
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "PERCENT", 1000, 500)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "AMOUNT", 1000, 500)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "PERCENT", 0, null)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "PERCENT", 10001, null)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), "AMOUNT", null, 0)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into promotions (id, name, effect_type, percent_bps, starts_at, ends_at) "
            + "values (?, 'x', 'PERCENT', 1000, now(), now() - interval '1 day')", UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("insert into promotions (id, name, effect_type, percent_bps, coupon_code) "
            + "values (?, 'x', 'PERCENT', 1000, 'kucuk harf')", UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void targetsComeBackWithNamesAndCatalogManagersCanListGroupsButNotCreateThem() throws Exception {
        UUID variant = variantId();
        String sku = jdbc.queryForObject("select sku from product_variants where id = ?", String.class, variant);
        String id = idOf(create(owner, percentBody("Hedef " + s, null, "10").replace("}",
            ",\"targets\":[{\"type\":\"VARIANT\",\"id\":\"" + variant + "\"}]}")).andExpect(status().isCreated()));

        mvc.perform(get(URL + "/" + id).with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.targets[0].type").value("VARIANT"))
            .andExpect(jsonPath("$.targets[0].name").value(org.hamcrest.Matchers.startsWith(sku)));
        mvc.perform(get("/api/v1/admin/customer-groups").with(user(admin(AdminRole.CATALOG_MANAGER)))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/customer-groups").with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/customer-groups").with(user(admin(AdminRole.CATALOG_MANAGER))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"XX\",\"name\":\"x\",\"validityDays\":30,\"active\":true}"))
            .andExpect(status().isForbidden());
    }
}
