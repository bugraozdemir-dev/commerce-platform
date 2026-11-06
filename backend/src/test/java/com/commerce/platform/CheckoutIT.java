package com.commerce.platform;

import com.commerce.platform.catalog.domain.*;
import com.commerce.platform.checkout.api.CreateSessionRequest;
import com.commerce.platform.checkout.application.CheckoutContext;
import com.commerce.platform.checkout.application.CheckoutService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class CheckoutIT {
    private static final String CONSENT = ",\"distanceSalesAccepted\":true,\"distanceSalesVersion\":\"draft-1\"";

    private String saved(String addressId) {
        return "{\"savedAddressId\":\"" + addressId + "\"" + CONSENT + "}";
    }
    private static final String QUOTE = "/api/v1/checkout/quote";
    private static final String SESSIONS = "/api/v1/checkout/sessions";
    private static final String ADDRESS = """
        {"recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
         "neighborhood":"Caferağa","addressLine":"Moda Cad. No:1 D:2","postalCode":"34710"}""";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;
    @Autowired WarehouseRepository warehouses;
    @Autowired CheckoutService checkout;

    record Account(UUID id, String email, Cookie session) {}

    UUID warehouseId;

    @BeforeEach
    void setUp() {
        // Bu testler kargo yöntemlerinin tam kontrolünü ister (diğer test sınıflarından kalanlar karışmasın).
        jdbc.update("delete from promotion_redemptions");
        jdbc.update("delete from promotion_targets");
        jdbc.update("delete from promotion_groups");
        jdbc.update("delete from promotions");
        jdbc.update("delete from shipping_methods");
        method("ARAS_STD", "ARAS", 5990, 50000L, false, true, 10);
        method("YURTICI_STD", "YURTICI", 6990, 75000L, false, true, 20);
        String s = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        warehouseId = warehouses.save(new Warehouse("K" + s, "Depo " + s, "İstanbul", null)).getId();
    }

    // ---------- yardımcılar
    private void method(String code, String carrier, long fee, Long threshold, boolean def, boolean active, int sort) {
        jdbc.update("""
            insert into shipping_methods (id, code, name, carrier_code, base_fee_minor, free_threshold_minor,
                tax_rate_percent, estimated_days_min, estimated_days_max, sort_order, is_active, is_default)
            values (?, ?, ?, ?, ?, ?, 20, 1, 3, ?, ?, ?)""",
            UUID.randomUUID(), code, code + " Standart", carrier, fee, threshold, sort, active, def);
    }

    private UUID variant(int onHand, long priceMinor) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Product p = new Product("Checkout Ürünü " + s, "checkout-" + s, null, null);
        p.update(p.getName(), p.getSlug(), null, null, ProductStatus.ACTIVE);
        p = products.save(p);
        UUID id = variants.save(new ProductVariant(p.getId(), "CO-" + s, "Varyant " + s, Map.of(), priceMinor, null,
            new BigDecimal("20"), null, null)).getId();
        if (onHand > 0) {
            jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
                UUID.randomUUID(), id, warehouseId, onHand);
        }
        return id;
    }

    private String cookieValue(MvcResult r, String name) {
        return r.getResponse().getHeaders("Set-Cookie").stream()
            .filter(h -> h.startsWith(name + "=")).map(h -> h.substring(name.length() + 1, h.indexOf(';')))
            .findFirst().orElse(null);
    }

    private Cookie guest(String key) {
        return new Cookie("CART_KEY", key);
    }

    private String addAsGuest(UUID variantId, int qty) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/cart/items").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variantId + "\",\"quantity\":" + qty + "}")).andExpect(status().isOk()).andReturn();
        return cookieValue(r, "CART_KEY");
    }

    private ResultActions quote(String key, String shippingMethod) throws Exception {
        var req = get(QUOTE).cookie(guest(key));
        return mvc.perform(shippingMethod == null ? req : req.param("shippingMethod", shippingMethod));
    }

    private ResultActions createSession(Cookie[] cookies, String body) throws Exception {
        return mvc.perform(post(SESSIONS).with(csrf()).cookie(cookies).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String guestBody() {
        return "{\"email\":\"misafir@example.com\",\"shippingAddress\":" + ADDRESS + CONSENT + "}";
    }

    private String sessionId(ResultActions created) throws Exception {
        return json.readTree(created.andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private Account registerCustomer() throws Exception {
        String email = "c-" + UUID.randomUUID() + "@example.com";
        String body = """
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}""".formatted(email);
        MvcResult r = mvc.perform(post("/api/v1/auth/register").with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        JsonNode node = json.readTree(r.getResponse().getContentAsString());
        return new Account(UUID.fromString(node.get("id").asText()), email, r.getResponse().getCookie("CUSTOMER_SESSION"));
    }

    private String savedAddress(Account who) throws Exception {
        String body = """
            {"label":"Ev","recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
             "neighborhood":"Caferağa","addressLine":"Moda Cad. No:1 D:2","postalCode":"34710","makeDefault":false}""";
        MvcResult r = mvc.perform(post("/api/v1/me/addresses").with(csrf()).cookie(who.session())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("id").asText();
    }

    private void addAsCustomer(Account who, UUID variantId, int qty) throws Exception {
        mvc.perform(post("/api/v1/cart/items").with(csrf()).cookie(who.session()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variantId + "\",\"quantity\":" + qty + "}")).andExpect(status().isOk());
    }

    // ---------- teklif
    @Test
    void quoteUsesTheDefaultFlagThenTheCheapestAndExplicitChoiceWins() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);

        quote(key, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.selectedShippingCode").value("ARAS_STD")) // varsayılan yok: en ucuz
            .andExpect(jsonPath("$.quote.shipping.feeMinor").value(5990))
            .andExpect(jsonPath("$.shippingOptions.length()").value(2));

        jdbc.update("update shipping_methods set is_default = true where code = 'YURTICI_STD'");
        quote(key, null).andExpect(jsonPath("$.selectedShippingCode").value("YURTICI_STD")); // bayrak kazanır
        quote(key, "ARAS_STD").andExpect(jsonPath("$.selectedShippingCode").value("ARAS_STD")); // açık seçim kazanır
        quote(key, "YOK").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SHIPPING_METHOD"));

        jdbc.update("update shipping_methods set is_default = false, is_active = false where code = 'YURTICI_STD'");
        quote(key, null).andExpect(jsonPath("$.selectedShippingCode").value("ARAS_STD")); // pasif yöntem seçilemez
        quote(key, "YURTICI_STD").andExpect(status().isBadRequest());
    }

    @Test
    void totalsAndIncludedTaxAreComputedByTheBackend() throws Exception {
        String key = addAsGuest(variant(10, 19990), 2);
        quote(key, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.quote.lines[0].lineTotalMinor").value(39980))
            .andExpect(jsonPath("$.quote.lines[0].lineTaxMinor").value(6663))
            .andExpect(jsonPath("$.quote.totals.itemsSubtotalMinor").value(39980))
            .andExpect(jsonPath("$.quote.totals.discountMinor").value(0))
            .andExpect(jsonPath("$.quote.totals.shippingMinor").value(5990))
            .andExpect(jsonPath("$.quote.totals.totalMinor").value(45970))
            .andExpect(jsonPath("$.quote.totals.taxIncludedMinor").value(7661)) // 6663 (ürün) + 998 (kargo)
            .andExpect(jsonPath("$.quote.totals.taxBreakdown.length()").value(1))
            .andExpect(jsonPath("$.hasIssues").value(false));
    }

    @Test
    void shippingIsFreeAtTheThresholdAndOptionsShowTheRemainder() throws Exception {
        String key = addAsGuest(variant(10, 25000), 2); // 50.000 kuruş
        quote(key, null).andExpect(status().isOk())
            .andExpect(jsonPath("$.quote.shipping.feeMinor").value(0))
            .andExpect(jsonPath("$.quote.shipping.free").value(true))
            .andExpect(jsonPath("$.quote.totals.totalMinor").value(50000))
            .andExpect(jsonPath("$.shippingOptions[?(@.code=='YURTICI_STD')].amountToFreeMinor").value(25000));
    }

    @Test
    void emptyCartAndMissingShippingMethodsAreExplicitErrors() throws Exception {
        mvc.perform(get(QUOTE)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CART_EMPTY"));
        String key = addAsGuest(variant(10, 10000), 1);
        jdbc.update("delete from shipping_methods");
        quote(key, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_SHIPPING_METHOD"));
    }

    @Test
    void quoteShowsCartIssuesButSessionCreationRefusesThem() throws Exception {
        UUID v = variant(5, 10000);
        String key = addAsGuest(v, 3);
        jdbc.update("update inventory_items set on_hand = 1 where variant_id = ?", v);

        quote(key, null).andExpect(status().isOk()).andExpect(jsonPath("$.hasIssues").value(true))
            .andExpect(jsonPath("$.quote.lines[0].issue").value("INSUFFICIENT_STOCK"));
        createSession(new Cookie[] {guest(key)}, guestBody()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CART_HAS_ISSUES"));
    }

    // ---------- misafir oturumu
    @Test
    void guestCreatesASessionAndOnlyTheSameGuestCanReadIt() throws Exception {
        String key = addAsGuest(variant(10, 19990), 2);
        ResultActions created = createSession(new Cookie[] {guest(key)}, guestBody()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("QUOTED"))
            .andExpect(jsonPath("$.contactEmail").value("misafir@example.com"))
            .andExpect(jsonPath("$.shippingAddress.phone").value("+905321234567"))
            .andExpect(jsonPath("$.billingAddress.addressLine").value("Moda Cad. No:1 D:2")) // fatura = teslimat
            .andExpect(jsonPath("$.quote.totals.totalMinor").value(45970))
            .andExpect(jsonPath("$.expiresAt").exists());
        String id = sessionId(created);

        mvc.perform(get(SESSIONS + "/" + id).cookie(guest(key))).andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id));
        String otherKey = addAsGuest(variant(10, 1000), 1);
        mvc.perform(get(SESSIONS + "/" + id).cookie(guest(otherKey))).andExpect(status().isNotFound());
        mvc.perform(get(SESSIONS + "/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void guestMustProvideEmailAndAddressAndAValidPhone() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);
        Cookie[] c = {guest(key)};
        createSession(c, "{\"shippingAddress\":" + ADDRESS + "}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("EMAIL_REQUIRED"));
        createSession(c, "{\"email\":\"misafir@example.com\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("ADDRESS_REQUIRED"));
        createSession(c, "{\"email\":\"misafir@example.com\",\"shippingAddress\":" + ADDRESS.replace("0532 123 45 67", "12345") + "}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PHONE"));
        createSession(c, "{\"email\":\"ayşe@example.com\",\"shippingAddress\":" + ADDRESS + "}")
            .andExpect(status().isBadRequest()); // ASCII olmayan e-posta
        createSession(c, "{\"email\":\"misafir@example.com\",\"savedAddressId\":\"" + UUID.randomUUID() + "\"}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADDRESS_NOT_ALLOWED"));
    }

    @Test
    void separateBillingAddressIsStoredAsGiven() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);
        String billing = ADDRESS.replace("Moda Cad. No:1 D:2", "Fatura Sk. No:9").replace("Ayşe Yılmaz", "Örnek Ltd.");
        createSession(new Cookie[] {guest(key)},
            "{\"email\":\"misafir@example.com\",\"shippingAddress\":" + ADDRESS + ",\"billingAddress\":" + billing + CONSENT + "}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.shippingAddress.addressLine").value("Moda Cad. No:1 D:2"))
            .andExpect(jsonPath("$.billingAddress.addressLine").value("Fatura Sk. No:9"))
            .andExpect(jsonPath("$.billingAddress.recipientName").value("Örnek Ltd."));
    }

    // ---------- müşteri oturumu
    @Test
    void customerUsesASavedAddressAndTheAccountEmail() throws Exception {
        Account a = registerCustomer();
        String addressId = savedAddress(a);
        addAsCustomer(a, variant(10, 10000), 1);

        createSession(new Cookie[] {a.session()}, saved(addressId)).andExpect(status().isCreated())
            .andExpect(jsonPath("$.contactEmail").value(a.email()))
            .andExpect(jsonPath("$.shippingAddress.phone").value("+905321234567"))
            .andExpect(jsonPath("$.shippingAddress.district").value("Kadıköy"));
    }

    @Test
    void customerAddressRulesAreEnforced() throws Exception {
        Account a = registerCustomer();
        Account stranger = registerCustomer();
        String addressId = savedAddress(a);
        addAsCustomer(a, variant(10, 10000), 1);
        addAsCustomer(stranger, variant(10, 10000), 1);
        Cookie[] mine = {a.session()};

        createSession(mine, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADDRESS_REQUIRED"));
        createSession(mine, "{\"savedAddressId\":\"" + addressId + "\",\"shippingAddress\":" + ADDRESS + "}")
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADDRESS_AMBIGUOUS"));
        // Başkasının kayıtlı adresi kullanılamaz:
        createSession(new Cookie[] {stranger.session()}, saved(addressId))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ADDRESS_NOT_FOUND"));
        // Başkasının oturumu okunamaz:
        String id = sessionId(createSession(mine, saved(addressId)).andExpect(status().isCreated()));
        mvc.perform(get(SESSIONS + "/" + id).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    @Test
    void guestCartMergesWhenALoggedInCustomerStartsCheckout() throws Exception {
        UUID v = variant(10, 10000);
        String key = addAsGuest(v, 2);
        Account a = registerCustomer();
        String addressId = savedAddress(a);

        MvcResult r = mvc.perform(post(SESSIONS).with(csrf()).cookie(a.session(), guest(key))
                .contentType(MediaType.APPLICATION_JSON).content(saved(addressId)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.quote.lines[0].quantity").value(2)).andReturn();
        assertThat(r.getResponse().getHeaders("Set-Cookie").stream()
            .anyMatch(h -> h.startsWith("CART_KEY=;") && h.contains("Max-Age=0"))).isTrue();
    }

    // ---------- oturum yaşam döngüsü
    @Test
    void aNewSessionSupersedesTheOldOne() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);
        Cookie[] c = {guest(key)};
        String first = sessionId(createSession(c, guestBody()).andExpect(status().isCreated()));
        String second = sessionId(createSession(c, guestBody()).andExpect(status().isCreated()));

        mvc.perform(get(SESSIONS + "/" + first).cookie(c)).andExpect(jsonPath("$.status").value("EXPIRED"));
        mvc.perform(get(SESSIONS + "/" + second).cookie(c)).andExpect(jsonPath("$.status").value("QUOTED"));
    }

    @Test
    void anExpiredQuoteIsReportedAsExpired() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);
        Cookie[] c = {guest(key)};
        String id = sessionId(createSession(c, guestBody()).andExpect(status().isCreated()));
        jdbc.update("update checkout_sessions set expires_at = now() - interval '1 minute' where id = ?", UUID.fromString(id));

        mvc.perform(get(SESSIONS + "/" + id).cookie(c)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EXPIRED"));
        assertThat(jdbc.queryForObject("select status from checkout_sessions where id = ?", String.class, UUID.fromString(id)))
            .isEqualTo("EXPIRED");
    }

    @Test
    void theSessionKeepsItsSnapshotWhenThePriceChangesLater() throws Exception {
        UUID v = variant(10, 10000);
        String key = addAsGuest(v, 1);
        Cookie[] c = {guest(key)};
        String id = sessionId(createSession(c, guestBody()).andExpect(status().isCreated()));

        jdbc.update("update product_variants set price_minor = 20000 where id = ?", v);

        mvc.perform(get(SESSIONS + "/" + id).cookie(c))
            .andExpect(jsonPath("$.quote.lines[0].unitPriceMinor").value(10000)); // saklanan teklif değişmez
        quote(key, null).andExpect(jsonPath("$.quote.lines[0].unitPriceMinor").value(20000)); // yeni teklif güncel fiyatı yansıtır
    }

    @Test
    void writesNeedCsrf() throws Exception {
        mvc.perform(post(SESSIONS).contentType(MediaType.APPLICATION_JSON).content(guestBody())).andExpect(status().isForbidden());
    }

    @Test
    void concurrentSessionCreationLeavesExactlyOneQuotedSession() throws Exception {
        Account a = registerCustomer();
        String addressId = savedAddress(a);
        addAsCustomer(a, variant(10, 10000), 1);

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return checkout.create(new CheckoutContext(a.id(), null),
                    new CreateSessionRequest(null, null, UUID.fromString(addressId), null, null, null, true, "draft-1"));
            }));
        }
        start.countDown();
        for (Future<?> f : futures) {
            f.get(); // hata varsa testi düşürür
        }
        pool.shutdown();

        assertThat(jdbc.queryForObject("select count(*) from checkout_sessions where customer_id = ?", Integer.class, a.id()))
            .isEqualTo(threads);
        assertThat(jdbc.queryForObject("select count(*) from checkout_sessions where customer_id = ? and status = 'QUOTED'",
            Integer.class, a.id())).isEqualTo(1);
    }

    @Test
    void theDistanceSalesAgreementMustBeAcceptedInTheCurrentVersion() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);
        Cookie[] c = {guest(key)};
        String base = "{\"email\":\"misafir@example.com\",\"shippingAddress\":" + ADDRESS;

        createSession(c, base + "}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("DISTANCE_SALES_NOT_ACCEPTED"));
        createSession(c, base + ",\"distanceSalesAccepted\":false,\"distanceSalesVersion\":\"draft-1\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("DISTANCE_SALES_NOT_ACCEPTED"));
        createSession(c, base + ",\"distanceSalesAccepted\":true,\"distanceSalesVersion\":\"eski-surum\"}").andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("TERMS_VERSION_MISMATCH"));
        createSession(c, base + ",\"distanceSalesAccepted\":true}").andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("TERMS_VERSION_MISMATCH"));
        assertThat(jdbc.queryForObject("select count(*) from checkout_sessions where contact_email = 'misafir@example.com' "
            + "and created_at > now() - interval '1 minute' and guest_key_hash is not null and distance_sales_version is null", Integer.class)).isZero();

        mvc.perform(get("/api/v1/checkout/terms")).andExpect(status().isOk()).andExpect(jsonPath("$.distanceSalesVersion").value("draft-1"));
    }

    @Test
    void theAcceptanceIsStoredWithVersionTimeAndAddress() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);
        String id = sessionId(createSession(new Cookie[] {guest(key)}, guestBody()).andExpect(status().isCreated()));
        assertThat(jdbc.queryForObject("select distance_sales_version from checkout_sessions where id = ?", String.class, UUID.fromString(id)))
            .isEqualTo("draft-1");
        assertThat(jdbc.queryForObject("select distance_sales_accepted_at is not null and consent_ip is not null "
            + "from checkout_sessions where id = ?", Boolean.class, UUID.fromString(id))).isTrue();
    }
}
