package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.catalog.domain.Product;
import com.commerce.platform.catalog.domain.ProductRepository;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class BrandAdminIT {

    private static final String BRANDS = "/api/v1/admin/catalog/brands";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AdminUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired ProductRepository products;
    @Autowired JdbcTemplate jdbc;

    AdminPrincipal owner;
    String s;

    @BeforeEach
    void setUp() {
        owner = AdminPrincipal.from(users.save(new AdminUser("b-" + UUID.randomUUID() + "@example.com",
            encoder.encode("not-used-password-1"), AdminRole.OWNER)));
        s = UUID.randomUUID().toString().substring(0, 8);
    }

    private ResultActions postBrand(String name) throws Exception {
        return mvc.perform(post(BRANDS).with(user(owner)).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"));
    }

    private UUID createBrand(String name) throws Exception {
        String body = postBrand(name).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(json.readTree(body).get("id").asText());
    }

    @Test
    void turkishSpellingVariantsAreTheSameBrand() throws Exception {
        createBrand("Mavi" + s);
        postBrand("MAVİ" + s.toUpperCase()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("BRAND_EXISTS"));
        postBrand("mavı" + s).andExpect(status().isConflict());
    }

    @Test
    void nameWithoutLettersOrDigitsIsRejected() throws Exception {
        postBrand("!!!").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_BRAND_NAME"));
    }

    @Test
    void renameFixesCasingButCannotCollideWithAnotherBrand() throws Exception {
        UUID a = createBrand("alfa" + s);
        createBrand("beta" + s);
        mvc.perform(put(BRANDS + "/" + a).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"ALFA" + s + "\",\"active\":true}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("ALFA" + s));
        mvc.perform(put(BRANDS + "/" + a).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Beta" + s + "\",\"active\":true}"))
            .andExpect(status().isConflict());
    }

    @Test
    void mergeMovesProductsAndRemovesSourceBrand() throws Exception {
        UUID source = createBrand("Kaynak" + s);
        UUID target = createBrand("Hedef" + s);
        products.save(new Product("P1 " + s, "p1-" + s, null, source));
        products.save(new Product("P2 " + s, "p2-" + s, null, source));

        mvc.perform(post(BRANDS + "/" + source + "/merge").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"targetId\":\"" + target + "\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.productCount").value(2));

        assertThat(jdbc.queryForObject("select count(*) from products where brand_id = ?", Integer.class, target)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from brands where id = ?", Integer.class, source)).isZero();
    }

    @Test
    void brandCannotBeMergedIntoItself() throws Exception {
        UUID a = createBrand("Tek" + s);
        mvc.perform(post(BRANDS + "/" + a + "/merge").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"targetId\":\"" + a + "\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SAME_BRAND"));
    }

    @Test
    void productCanUseBrandButNotAnInactiveOne() throws Exception {
        UUID brand = createBrand("Marka" + s);
        String body = """
            {"name":"Ürün","slug":"urun-%s","brandId":"%s","categoryIds":[],
             "variants":[{"sku":"BR-%s","name":"V","priceMinor":1000,"taxRatePercent":20}]}
            """.formatted(s, brand, s);
        mvc.perform(post("/api/v1/admin/catalog/products").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.brandName").value("Marka" + s));

        mvc.perform(put(BRANDS + "/" + brand).with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Marka" + s + "\",\"active\":false}")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/catalog/products").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("urun-" + s, "urun2-" + s).replace("BR-" + s, "BR2-" + s)))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BRAND_INACTIVE"));
    }
}
