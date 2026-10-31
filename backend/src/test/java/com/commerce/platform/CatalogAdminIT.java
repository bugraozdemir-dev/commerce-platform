package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MvcResult;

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
class CatalogAdminIT {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AdminUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;

    AdminPrincipal owner;
    String suffix;

    @BeforeEach
    void setUp() {
        owner = principal(AdminRole.OWNER);
        suffix = UUID.randomUUID().toString().substring(0, 8);
    }

    private AdminPrincipal principal(AdminRole role) {
        AdminUser u = users.save(new AdminUser("a-" + UUID.randomUUID() + "@example.com",
            encoder.encode("not-used-password-1"), role));
        return AdminPrincipal.from(u);
    }

    private String productBody(String slug, String sku, long priceMinor) {
        return """
            {"name":"Test Tişört","slug":"%s","description":"Açıklama","categoryIds":[],
             "variants":[{"sku":"%s","name":"Kırmızı / M","attributes":{"renk":"Kırmızı","beden":"M"},
             "priceMinor":%d,"taxRatePercent":20,"weightGrams":250}]}
            """.formatted(slug, sku, priceMinor);
    }

    private MvcResult createProduct(String slug, String sku) throws Exception {
        return mvc.perform(post("/api/v1/admin/catalog/products").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(productBody(slug, sku, 19990)))
            .andExpect(status().isCreated()).andReturn();
    }

    @Test
    void createProductThenGetAndSearch() throws Exception {
        String slug = "tisort-" + suffix;
        MvcResult created = createProduct(slug, "SKU-" + suffix);
        String id = json.readTree(created.getResponse().getContentAsString()).get("id").asText();

        mvc.perform(get("/api/v1/admin/catalog/products/" + id).with(user(owner)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DRAFT"))
            .andExpect(jsonPath("$.variants[0].sku").value("SKU-" + suffix))
            .andExpect(jsonPath("$.variants[0].priceMinor").value(19990))
            .andExpect(jsonPath("$.variants[0].currency").value("TRY"))
            .andExpect(jsonPath("$.variants[0].attributes.renk").value("Kırmızı"));

        mvc.perform(get("/api/v1/admin/catalog/products").param("q", slug.substring(0, 6).toUpperCase())
                .param("status", "DRAFT").with(user(owner)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").isNumber());

        Integer audited = jdbc.queryForObject(
            "select count(*) from admin_audit_log where action = 'PRODUCT_CREATED' and resource_id = ?",
            Integer.class, id);
        assertThat(audited).isEqualTo(1);
    }

    @Test
    void duplicateSkuReturns409() throws Exception {
        createProduct("urun-a-" + suffix, "DUP-" + suffix);
        mvc.perform(post("/api/v1/admin/catalog/products").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(productBody("urun-b-" + suffix, "DUP-" + suffix, 1000)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SKU_TAKEN"));
    }

    @Test
    void duplicateSlugReturns409() throws Exception {
        createProduct("ayni-slug-" + suffix, "S1-" + suffix);
        mvc.perform(post("/api/v1/admin/catalog/products").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(productBody("ayni-slug-" + suffix, "S2-" + suffix, 1000)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SLUG_TAKEN"));
    }

    @Test
    void negativePriceReturns400() throws Exception {
        mvc.perform(post("/api/v1/admin/catalog/products").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(productBody("neg-" + suffix, "NEG-" + suffix, -1)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void publishProduct() throws Exception {
        MvcResult created = createProduct("yayin-" + suffix, "PUB-" + suffix);
        String id = json.readTree(created.getResponse().getContentAsString()).get("id").asText();
        mvc.perform(put("/api/v1/admin/catalog/products/" + id).with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Test Tişört\",\"slug\":\"yayin-" + suffix + "\",\"status\":\"ACTIVE\",\"categoryIds\":[]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void categoryCannotBeMovedUnderItsOwnChild() throws Exception {
        String aId = createCategory("kat-a-" + suffix, null);
        String bId = createCategory("kat-b-" + suffix, aId);
        mvc.perform(put("/api/v1/admin/catalog/categories/" + aId).with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"A\",\"slug\":\"kat-a-" + suffix + "\",\"parentId\":\"" + bId + "\",\"sortOrder\":0,\"active\":true}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("CATEGORY_CYCLE"));
    }

    private String createCategory(String slug, String parentId) throws Exception {
        String parent = parentId == null ? "null" : "\"" + parentId + "\"";
        MvcResult r = mvc.perform(post("/api/v1/admin/catalog/categories").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"K\",\"slug\":\"" + slug + "\",\"parentId\":" + parent + ",\"sortOrder\":0,\"active\":true}"))
            .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("id").asText();
    }

    @Test
    void supportRoleIsForbidden() throws Exception {
        mvc.perform(get("/api/v1/admin/catalog/products").with(user(principal(AdminRole.SUPPORT))))
            .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedIs401() throws Exception {
        mvc.perform(get("/api/v1/admin/catalog/products")).andExpect(status().isUnauthorized());
    }

    @Test
    void lastActiveVariantOfPublishedProductCannotBeDeactivated() throws Exception {
        MvcResult created = createProduct("son-" + suffix, "LAST-" + suffix);
        JsonNode node = json.readTree(created.getResponse().getContentAsString());
        String productId = node.get("id").asText();
        String variantId = node.get("variants").get(0).get("id").asText();

        mvc.perform(put("/api/v1/admin/catalog/products/" + productId).with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Test Tişört\",\"slug\":\"son-" + suffix + "\",\"status\":\"ACTIVE\",\"categoryIds\":[]}"))
            .andExpect(status().isOk());

        String deactivate = "{\"name\":\"V\",\"attributes\":{},\"priceMinor\":19990,\"taxRatePercent\":20,\"status\":\"INACTIVE\"}";
        mvc.perform(put("/api/v1/admin/catalog/variants/" + variantId).with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(deactivate))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("LAST_ACTIVE_VARIANT"));

        // İkinci aktif varyant eklenince ilkini pasife almak serbest.
        mvc.perform(post("/api/v1/admin/catalog/products/" + productId + "/variants").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"LAST2-" + suffix + "\",\"name\":\"V2\",\"priceMinor\":1000,\"taxRatePercent\":20}"))
            .andExpect(status().isCreated());
        mvc.perform(put("/api/v1/admin/catalog/variants/" + variantId).with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(deactivate))
            .andExpect(status().isOk());
    }
}
