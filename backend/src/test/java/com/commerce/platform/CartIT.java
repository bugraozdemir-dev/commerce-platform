package com.commerce.platform;

import com.commerce.platform.cart.application.CartContext;
import com.commerce.platform.cart.application.CartService;
import com.commerce.platform.catalog.domain.*;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class CartIT {

    private static final String CART = "/api/v1/cart";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;
    @Autowired WarehouseRepository warehouses;
    @Autowired CartService cartService;

    record Account(UUID id, Cookie session) {}

    UUID warehouseId;

    @BeforeEach
    void setUp() {
        String s = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        warehouseId = warehouses.save(new Warehouse("C" + s, "Depo " + s, "İstanbul", null)).getId();
    }

    // ---------- yardımcılar
    private UUID variant(boolean productActive, int onHand, long priceMinor) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Product p = new Product("Sepet Ürünü " + s, "sepet-" + s, null, null);
        if (productActive) {
            p.update(p.getName(), p.getSlug(), null, null, ProductStatus.ACTIVE);
        }
        p = products.save(p);
        UUID id = variants.save(new ProductVariant(p.getId(), "CART-" + s, "Varyant " + s, Map.of("renk", "Kırmızı"),
            priceMinor, null, new BigDecimal("20"), null, null)).getId();
        if (onHand > 0) {
            jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
                UUID.randomUUID(), id, warehouseId, onHand);
        }
        return id;
    }

    private Account registerCustomer() throws Exception {
        String body = """
            {"email":"k-%s@example.com","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}
            """.formatted(UUID.randomUUID());
        MvcResult r = mvc.perform(post("/api/v1/auth/register").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        JsonNode node = json.readTree(r.getResponse().getContentAsString());
        return new Account(UUID.fromString(node.get("id").asText()), r.getResponse().getCookie("CUSTOMER_SESSION"));
    }

    private ResultActions add(UUID variantId, int qty, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder req = post(CART + "/items").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variantId + "\",\"quantity\":" + qty + "}");
        if (cookies.length > 0) {
            req.cookie(cookies);
        }
        return mvc.perform(req);
    }

    private String setCookieValue(MvcResult r, String name) {
        return r.getResponse().getHeaders("Set-Cookie").stream()
            .filter(h -> h.startsWith(name + "=")).map(h -> h.substring(name.length() + 1, h.indexOf(';')))
            .findFirst().orElse(null);
    }

    private boolean cartCookieCleared(MvcResult r) {
        return r.getResponse().getHeaders("Set-Cookie").stream()
            .anyMatch(h -> h.startsWith("CART_KEY=;") && h.contains("Max-Age=0"));
    }

    private Cookie guest(String key) {
        return new Cookie("CART_KEY", key);
    }

    // ---------- misafir sepeti
    @Test
    void guestAddsItemAndGetsHttpOnlyCookie() throws Exception {
        UUID v = variant(true, 10, 19990);
        MvcResult r = add(v, 2).andExpect(status().isOk())
            .andExpect(jsonPath("$.itemCount").value(2))
            .andExpect(jsonPath("$.subtotalMinor").value(39980))
            .andExpect(jsonPath("$.items[0].unitPriceMinor").value(19990))
            .andExpect(jsonPath("$.items[0].lineTotalMinor").value(39980))
            .andExpect(jsonPath("$.items[0].attributes.renk").value("Kırmızı"))
            .andExpect(jsonPath("$.items[0].issue").doesNotExist())
            .andReturn();
        String key = setCookieValue(r, "CART_KEY");
        assertThat(key).hasSize(43);
        assertThat(r.getResponse().getHeaders("Set-Cookie").stream().anyMatch(h -> h.startsWith("CART_KEY=") && h.contains("HttpOnly"))).isTrue();

        mvc.perform(get(CART).cookie(guest(key))).andExpect(status().isOk()).andExpect(jsonPath("$.itemCount").value(2));
    }

    @Test
    void addingSameVariantAccumulates() throws Exception {
        UUID v = variant(true, 10, 1000);
        String key = setCookieValue(add(v, 2).andReturn(), "CART_KEY");
        add(v, 3, guest(key)).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].quantity").value(5));
    }

    @Test
    void keyIsStoredOnlyAsHash() throws Exception {
        String key = setCookieValue(add(variant(true, 5, 1000), 1).andReturn(), "CART_KEY");
        assertThat(jdbc.queryForObject("select count(*) from carts where guest_key_hash = ?", Integer.class, key)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from carts where guest_key_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')",
            Integer.class, key)).isEqualTo(1);
    }

    @Test
    void cannotAddMoreThanStockOrUnavailableOrUnknown() throws Exception {
        add(variant(true, 3, 1000), 4).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        add(variant(true, 0, 1000), 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        add(variant(false, 10, 1000), 1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VARIANT_UNAVAILABLE"));
        add(UUID.randomUUID(), 1).andExpect(status().isNotFound());
    }

    @Test
    void quantityLimitsAreValidated() throws Exception {
        UUID v = variant(true, 200, 1000);
        add(v, 0).andExpect(status().isBadRequest());
        add(v, 100).andExpect(status().isBadRequest());
        String key = setCookieValue(add(v, 99).andExpect(status().isOk()).andReturn(), "CART_KEY");
        add(v, 1, guest(key)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("QUANTITY_LIMIT"));
    }

    @Test
    void setQuantityAndRemove() throws Exception {
        UUID v = variant(true, 10, 1000);
        String key = setCookieValue(add(v, 2).andReturn(), "CART_KEY");

        mvc.perform(put(CART + "/items/" + v).with(csrf()).cookie(guest(key)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":5}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].quantity").value(5));
        mvc.perform(put(CART + "/items/" + v).with(csrf()).cookie(guest(key)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":11}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        mvc.perform(put(CART + "/items/" + UUID.randomUUID()).with(csrf()).cookie(guest(key)).contentType(MediaType.APPLICATION_JSON)
            .content("{\"quantity\":1}")).andExpect(status().isNotFound());

        mvc.perform(delete(CART + "/items/" + v).with(csrf()).cookie(guest(key)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.itemCount").value(0));
        mvc.perform(delete(CART + "/items/" + v).with(csrf()).cookie(guest(key))).andExpect(status().isOk());
    }

    @Test
    void garbageCookieIsIgnored() throws Exception {
        mvc.perform(get(CART).cookie(guest("bozuk"))).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
        MvcResult r = add(variant(true, 5, 1000), 1, guest("x".repeat(43))).andExpect(status().isOk()).andReturn();
        assertThat(setCookieValue(r, "CART_KEY")).isNotNull().isNotEqualTo("x".repeat(43));
    }

    @Test
    void writesNeedCsrf() throws Exception {
        mvc.perform(post(CART + "/items").contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + UUID.randomUUID() + "\",\"quantity\":1}")).andExpect(status().isForbidden());
    }

    @Test
    void stockDroppingLaterShowsIssueAndExcludesUnavailableFromSubtotal() throws Exception {
        UUID a = variant(true, 5, 1000);
        UUID b = variant(true, 5, 2000);
        String key = setCookieValue(add(a, 2).andReturn(), "CART_KEY");
        add(b, 1, guest(key)).andExpect(status().isOk());

        jdbc.update("update inventory_items set on_hand = 1 where variant_id = ?", a);
        jdbc.update("update products set status = 'ARCHIVED' where id = (select product_id from product_variants where id = ?)", b);

        mvc.perform(get(CART).cookie(guest(key))).andExpect(status().isOk())
            .andExpect(jsonPath("$.hasIssues").value(true))
            .andExpect(jsonPath("$.items[?(@.variantId=='" + a + "')].issue").value("INSUFFICIENT_STOCK"))
            .andExpect(jsonPath("$.items[?(@.variantId=='" + b + "')].issue").value("UNAVAILABLE"))
            .andExpect(jsonPath("$.subtotalMinor").value(2000)); // yalnızca A (2 x 1000); B hariç
    }

    // ---------- müşteri sepeti ve birleştirme
    @Test
    void customerCartPersistsAcrossLogins() throws Exception {
        UUID v = variant(true, 10, 1000);
        Account c = registerCustomer();
        add(v, 2, c.session()).andExpect(status().isOk());

        String email = jdbc.queryForObject("select email from customers where id = ?", String.class, c.id());
        MvcResult login = mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"uzun-bir-parola-123\"}")).andExpect(status().isOk()).andReturn();
        mvc.perform(get(CART).cookie(login.getResponse().getCookie("CUSTOMER_SESSION")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.itemCount").value(2));
    }

    @Test
    void guestCartMergesIntoCustomerCartAndCookieIsCleared() throws Exception {
        UUID a = variant(true, 10, 10000);
        UUID b = variant(true, 10, 5000);
        Account c = registerCustomer();
        add(a, 1, c.session()).andExpect(status().isOk());

        String key = setCookieValue(add(a, 2).andReturn(), "CART_KEY");
        add(b, 1, guest(key)).andExpect(status().isOk());

        MvcResult merged = mvc.perform(get(CART).cookie(c.session(), guest(key))).andExpect(status().isOk())
            .andExpect(jsonPath("$.itemCount").value(4))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[?(@.variantId=='" + a + "')].quantity").value(3))
            .andExpect(jsonPath("$.items[?(@.variantId=='" + b + "')].quantity").value(1))
            .andReturn();
        assertThat(cartCookieCleared(merged)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from carts where guest_key_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')",
            Integer.class, key)).isZero();

        mvc.perform(get(CART).cookie(c.session())).andExpect(jsonPath("$.itemCount").value(4));
    }

    @Test
    void mergeClampsToStock() throws Exception {
        UUID a = variant(true, 2, 1000);
        Account c = registerCustomer();
        add(a, 1, c.session()).andExpect(status().isOk());
        String key = setCookieValue(add(a, 2).andReturn(), "CART_KEY");

        mvc.perform(get(CART).cookie(c.session(), guest(key))).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].quantity").value(2)); // 1 + 2 = 3 > stok 2
    }

    @Test
    void mergeSkipsItemsThatAreNoLongerSellable() throws Exception {
        UUID b = variant(true, 5, 1000);
        String key = setCookieValue(add(b, 1).andReturn(), "CART_KEY");
        jdbc.update("update products set status = 'ARCHIVED' where id = (select product_id from product_variants where id = ?)", b);
        Account c = registerCustomer();

        mvc.perform(get(CART).cookie(c.session(), guest(key))).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void guestCartBecomesCustomerCartWhenCustomerHasNone() throws Exception {
        UUID a = variant(true, 5, 1000);
        String key = setCookieValue(add(a, 2).andReturn(), "CART_KEY");
        Account c = registerCustomer();

        mvc.perform(get(CART).cookie(c.session(), guest(key))).andExpect(status().isOk())
            .andExpect(jsonPath("$.itemCount").value(2));
        assertThat(jdbc.queryForObject("select count(*) from carts where customer_id = ? and status = 'ACTIVE'", Integer.class, c.id()))
            .isEqualTo(1);
    }

    @Test
    void concurrentAddsToTheSameLineAreNotLost() throws Exception {
        UUID v = variant(true, 100, 1000);
        Account c = registerCustomer();

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return cartService.addItem(new CartContext(c.id(), null), v, 1);
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(jdbc.queryForObject("select count(*) from carts where customer_id = ? and status = 'ACTIVE'", Integer.class, c.id()))
            .isEqualTo(1);
        assertThat(jdbc.queryForObject("""
            select ci.quantity from cart_items ci join carts ca on ca.id = ci.cart_id
             where ca.customer_id = ? and ci.variant_id = ?""", Integer.class, c.id(), v)).isEqualTo(threads);
    }
}
