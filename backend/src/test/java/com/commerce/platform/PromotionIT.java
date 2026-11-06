package com.commerce.platform;

import com.commerce.platform.catalog.domain.*;
import com.commerce.platform.checkout.application.CheckoutContext;
import com.commerce.platform.checkout.application.CheckoutService;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.notifications.infrastructure.OutboxWorker;
import com.commerce.platform.shared.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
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
import org.springframework.mail.SimpleMailMessage;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class PromotionIT {

    private static final String CONSENT = ",\"distanceSalesAccepted\":true,\"distanceSalesVersion\":\"draft-1\"";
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
    @Autowired CategoryRepository categories;
    @Autowired WarehouseRepository warehouses;
    @Autowired CheckoutService checkout;
    @Autowired OutboxWorker worker;
    @Autowired CapturingMailConfig.CapturingMailSender mail;

    record Account(UUID id, String email, Cookie session) {}
    record Basket(String key, String sessionId) {}

    UUID warehouseId;
    String s;

    @BeforeEach
    void setUp() {
        clean();
        jdbc.update("delete from shipping_methods");
        jdbc.update("""
            insert into shipping_methods (id, code, name, carrier_code, base_fee_minor, free_threshold_minor,
                tax_rate_percent, estimated_days_min, estimated_days_max, sort_order, is_active, is_default)
            values (?, 'ARAS_STD', 'ARAS_STD Standart', 'ARAS', 5990, 50000, 20, 1, 3, 10, true, false)""", UUID.randomUUID());
        s = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        warehouseId = warehouses.save(new Warehouse("P" + s, "Depo " + s, "İstanbul", null)).getId();
        mail.sent.clear();
    }

    @AfterEach
    void tearDown() {
        clean(); // otomatik kampanyalar diğer test sınıflarının fiyatlarını etkilemesin
    }

    private void clean() {
        jdbc.update("delete from promotion_redemptions");
        jdbc.update("delete from promotion_targets");
        jdbc.update("delete from promotion_groups");
        jdbc.update("delete from promotions");
    }

    // ---------- veri yardımcıları
    private UUID promo(String name, String coupon, String effect, Integer bps, Long amount, boolean stackable) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into promotions (id, name, coupon_code, effect_type, percent_bps, amount_minor, stackable) values (?, ?, ?, ?, ?, ?, ?)",
            id, name, coupon, effect, bps, amount, stackable);
        return id;
    }

    private UUID percentPromo(String name, String coupon, int percent, boolean stackable) {
        return promo(name, coupon, "PERCENT", percent * 100, null, stackable);
    }

    private void studentsOnly(UUID promotionId) {
        jdbc.update("insert into promotion_groups (promotion_id, group_id) values (?, (select id from customer_groups where code = 'STUDENT'))", promotionId);
    }

    private void membership(UUID customerId, String validUntilExpression) {
        jdbc.update("insert into customer_group_memberships (id, customer_id, group_id, status, valid_until) values "
            + "(?, ?, (select id from customer_groups where code = 'STUDENT'), 'APPROVED', " + validUntilExpression + ")", UUID.randomUUID(), customerId);
    }

    private UUID variantWith(UUID categoryId, int onHand, long priceMinor) {
        String v = UUID.randomUUID().toString().substring(0, 8);
        Product p = new Product("Kampanyalı Ürün " + v, "kampanyali-" + v, null, null);
        p.update(p.getName(), p.getSlug(), null, null, ProductStatus.ACTIVE);
        if (categoryId != null) {
            p.replaceCategories(List.of(categoryId));
        }
        p = products.save(p);
        UUID id = variants.save(new ProductVariant(p.getId(), "PM-" + v, "Varyant " + v, Map.of(), priceMinor, null,
            new BigDecimal("20"), null, null)).getId();
        if (onHand > 0) {
            jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
                UUID.randomUUID(), id, warehouseId, onHand);
        }
        return id;
    }

    private UUID variant(int onHand, long priceMinor) {
        return variantWith(null, onHand, priceMinor);
    }

    private int reserved(UUID variantId) {
        return jdbc.queryForObject("select coalesce(sum(reserved), 0) from inventory_items where variant_id = ?", Integer.class, variantId);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    // ---------- HTTP yardımcıları
    private String cookieValue(MvcResult r, String name) {
        return r.getResponse().getHeaders("Set-Cookie").stream()
            .filter(h -> h.startsWith(name + "=")).map(h -> h.substring(name.length() + 1, h.indexOf(';'))).findFirst().orElse(null);
    }

    private Cookie guest(String key) {
        return new Cookie("CART_KEY", key);
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    private String addAsGuest(UUID variantId, int qty) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/cart/items").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variantId + "\",\"quantity\":" + qty + "}")).andExpect(status().isOk()).andReturn();
        return cookieValue(r, "CART_KEY");
    }

    private void addToCart(Cookie cookie, UUID variantId, int qty) throws Exception {
        mvc.perform(post("/api/v1/cart/items").with(csrf()).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variantId + "\",\"quantity\":" + qty + "}")).andExpect(status().isOk());
    }

    private ResultActions quote(Cookie cookie, String coupon) throws Exception {
        var request = get(QUOTE).cookie(cookie);
        return mvc.perform(coupon == null ? request : request.param("coupon", coupon));
    }

    private String sessionBody(String coupon) {
        return "{\"email\":\"misafir@example.com\",\"shippingAddress\":" + ADDRESS
            + (coupon == null ? "" : ",\"couponCode\":\"" + coupon + "\"") + CONSENT + "}";
    }

    private Basket guestBasket(UUID variantId, int qty, String coupon) throws Exception {
        String key = addAsGuest(variantId, qty);
        MvcResult r = mvc.perform(post(SESSIONS).with(csrf()).cookie(guest(key)).contentType(MediaType.APPLICATION_JSON)
            .content(sessionBody(coupon))).andExpect(status().isCreated()).andReturn();
        return new Basket(key, body(r).get("id").asText());
    }

    private ResultActions confirm(Basket b) throws Exception {
        return mvc.perform(post(SESSIONS + "/" + b.sessionId() + "/confirm").with(csrf()).cookie(guest(b.key())));
    }

    private Account registerCustomer() throws Exception {
        String email = "pr-" + UUID.randomUUID() + "@example.com";
        String reg = """
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}""".formatted(email);
        MvcResult r = mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(reg))
            .andExpect(status().isCreated()).andReturn();
        return new Account(UUID.fromString(body(r).get("id").asText()), email, r.getResponse().getCookie("CUSTOMER_SESSION"));
    }

    private String customerOrder(Account who, UUID variantId, int qty, String coupon) throws Exception {
        String address = """
            {"label":"Ev","recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
             "addressLine":"Moda Cad. No:1 D:2","postalCode":"34710","makeDefault":false}""";
        String addressId = body(mvc.perform(post("/api/v1/me/addresses").with(csrf()).cookie(who.session())
            .contentType(MediaType.APPLICATION_JSON).content(address)).andExpect(status().isCreated()).andReturn()).get("id").asText();
        addToCart(who.session(), variantId, qty);
        String sessionBody = "{\"savedAddressId\":\"" + addressId + "\"" + (coupon == null ? "" : ",\"couponCode\":\"" + coupon + "\"") + CONSENT + "}";
        String sessionId = body(mvc.perform(post(SESSIONS).with(csrf()).cookie(who.session()).contentType(MediaType.APPLICATION_JSON)
            .content(sessionBody)).andExpect(status().isCreated()).andReturn()).get("id").asText();
        MvcResult r = mvc.perform(post(SESSIONS + "/" + sessionId + "/confirm").with(csrf()).cookie(who.session()))
            .andExpect(status().isCreated()).andReturn();
        return body(r).get("order").get("orderNumber").asText();
    }

    private SimpleMailMessage mailFor(String recipient, String subjectPart) {
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 20) {
            // kuyruk boşalana kadar
        }
        return mail.sent.stream().filter(m -> recipient.equals(m.getTo()[0]) && m.getSubject().contains(subjectPart))
            .reduce((a, b) -> b).orElse(null);
    }

    // ---------- teklif: otomatik kampanya, KDV, kargo eşiği
    @Test
    void anAutomaticPromotionReducesTheQuoteAndTaxIsComputedOnTheDiscountedAmount() throws Exception {
        percentPromo("Otomatik " + s, null, 25, false);
        String key = addAsGuest(variant(10, 20000), 1);

        quote(guest(key), null).andExpect(status().isOk())
            .andExpect(jsonPath("$.quote.lines[0].unitPriceMinor").value(20000))
            .andExpect(jsonPath("$.quote.lines[0].discountMinor").value(5000))
            .andExpect(jsonPath("$.quote.lines[0].lineTotalMinor").value(15000))
            .andExpect(jsonPath("$.quote.lines[0].lineTaxMinor").value(2500))     // 15000 * 20 / 120
            .andExpect(jsonPath("$.quote.totals.itemsSubtotalMinor").value(20000))
            .andExpect(jsonPath("$.quote.totals.discountMinor").value(5000))
            .andExpect(jsonPath("$.quote.totals.shippingMinor").value(5990))
            .andExpect(jsonPath("$.quote.totals.totalMinor").value(20990))
            .andExpect(jsonPath("$.quote.totals.taxIncludedMinor").value(3498))   // 2500 + 998 (kargo)
            .andExpect(jsonPath("$.quote.discounts[0].discountMinor").value(5000))
            .andExpect(jsonPath("$.quote.discounts[0].name").value("Otomatik " + s))
            .andExpect(jsonPath("$.coupon").doesNotExist());
    }

    @Test
    void theFreeShippingThresholdLooksAtTheDiscountedSubtotal() throws Exception {
        UUID promotion = percentPromo("Eşik " + s, null, 20, false);
        String key = addAsGuest(variant(10, 30000), 2); // 60.000: indirimsiz eşiği (50.000) aşar

        quote(guest(key), null).andExpect(status().isOk()) // indirimli 48.000: eşiğin altında
            .andExpect(jsonPath("$.quote.totals.discountMinor").value(12000))
            .andExpect(jsonPath("$.quote.shipping.feeMinor").value(5990))
            .andExpect(jsonPath("$.quote.totals.totalMinor").value(53990));

        jdbc.update("update promotions set is_active = false where id = ?", promotion);
        quote(guest(key), null).andExpect(jsonPath("$.quote.shipping.feeMinor").value(0))
            .andExpect(jsonPath("$.quote.totals.totalMinor").value(60000));
    }

    @Test
    void stackablePromotionsCompoundAndTheTotalIsCapped() throws Exception {
        percentPromo("Temel " + s, null, 10, false);
        percentPromo("Ek " + s, null, 10, true);
        String key = addAsGuest(variant(10, 20000), 1);
        quote(guest(key), null).andExpect(jsonPath("$.quote.lines[0].discountMinor").value(3800))   // 2000 + %10 of 18000
            .andExpect(jsonPath("$.quote.discounts[0].discountMinor").value(2000))
            .andExpect(jsonPath("$.quote.discounts[1].discountMinor").value(1800));

        clean();
        percentPromo("A60 " + s, null, 60, false);
        percentPromo("S50 " + s, null, 50, true);
        String key2 = addAsGuest(variant(10, 10000), 1);
        quote(guest(key2), null).andExpect(jsonPath("$.quote.totals.discountMinor").value(7000))      // %70 üst sınır
            .andExpect(jsonPath("$.quote.discounts[0].discountMinor").value(6000))
            .andExpect(jsonPath("$.quote.discounts[1].discountMinor").value(1000));
    }

    @Test
    void categoryTargetsCoverDescendantCategories() throws Exception {
        Category parent = categories.save(new Category("Giyim " + s, "giyim-" + s, null, 0, true));
        Category child = categories.save(new Category("Tişört " + s, "tisort-" + s, parent.getId(), 0, true));
        UUID inChild = variantWith(child.getId(), 10, 10000);
        UUID plain = variant(10, 10000);
        UUID promotion = percentPromo("Kategori " + s, null, 10, false);
        jdbc.update("insert into promotion_targets (promotion_id, target_type, target_id) values (?, 'CATEGORY', ?)", promotion, parent.getId());

        String key = addAsGuest(inChild, 1);
        addToCart(guest(key), plain, 1);
        quote(guest(key), null).andExpect(status().isOk())
            .andExpect(jsonPath("$.quote.lines[?(@.variantId=='" + inChild + "')].discountMinor").value(1000))
            .andExpect(jsonPath("$.quote.lines[?(@.variantId=='" + plain + "')].discountMinor").value(0))
            .andExpect(jsonPath("$.quote.totals.discountMinor").value(1000));
    }

    // ---------- kupon
    @Test
    void aCouponAppliesOnlyWhenGivenAndReportsWhyItDoesNot() throws Exception {
        UUID promotion = percentPromo("Kupon " + s, "CP" + s, 10, false);
        String key = addAsGuest(variant(10, 10000), 1);

        quote(guest(key), null).andExpect(jsonPath("$.quote.totals.discountMinor").value(0)).andExpect(jsonPath("$.coupon").doesNotExist());
        quote(guest(key), "cp" + s.toLowerCase()).andExpect(jsonPath("$.coupon.status").value("APPLIED"))
            .andExpect(jsonPath("$.quote.totals.discountMinor").value(1000));
        quote(guest(key), "YOK" + s).andExpect(jsonPath("$.coupon.status").value("INVALID")).andExpect(jsonPath("$.coupon.reason").value("UNKNOWN"))
            .andExpect(jsonPath("$.coupon.message").isNotEmpty()).andExpect(jsonPath("$.quote.totals.discountMinor").value(0));

        jdbc.update("update promotions set starts_at = now() + interval '1 day' where id = ?", promotion);
        quote(guest(key), "CP" + s).andExpect(jsonPath("$.coupon.reason").value("NOT_STARTED"));
        jdbc.update("update promotions set starts_at = null, ends_at = now() - interval '1 hour' where id = ?", promotion);
        quote(guest(key), "CP" + s).andExpect(jsonPath("$.coupon.reason").value("EXPIRED"));
        jdbc.update("update promotions set ends_at = null, is_active = false where id = ?", promotion);
        quote(guest(key), "CP" + s).andExpect(jsonPath("$.coupon.reason").value("UNKNOWN"));
    }

    @Test
    void aBetterAutomaticPromotionSupersedesTheCouponWithoutSpendingIt() throws Exception {
        percentPromo("Otomatik " + s, null, 30, false);
        UUID coupon = percentPromo("Kupon " + s, "SUP" + s, 10, false);
        UUID v = variant(10, 10000);
        String key = addAsGuest(v, 1);

        quote(guest(key), "SUP" + s).andExpect(jsonPath("$.coupon.status").value("SUPERSEDED"))
            .andExpect(jsonPath("$.coupon.reason").value("BETTER_OFFER")).andExpect(jsonPath("$.quote.totals.discountMinor").value(3000));

        Basket basket = guestBasket(v, 1, "SUP" + s); // oturum açılır (kupon geçerli sayılır)
        confirm(basket).andExpect(status().isCreated()).andExpect(jsonPath("$.order.totals.discountMinor").value(3000));
        assertThat(count("select count(*) from promotion_redemptions")).isEqualTo(1);
        assertThat(count("select count(*) from promotion_redemptions where promotion_id = ?", coupon)).isZero();
    }

    @Test
    void aSessionCannotBeOpenedWithAnInvalidCoupon() throws Exception {
        String key = addAsGuest(variant(10, 10000), 1);
        mvc.perform(post(SESSIONS).with(csrf()).cookie(guest(key)).contentType(MediaType.APPLICATION_JSON).content(sessionBody("YOK" + s)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COUPON_INVALID"))
            .andExpect(jsonPath("$.fieldErrors.reason").value("UNKNOWN"));
        assertThat(count("select count(*) from checkout_sessions where guest_key_hash is not null and coupon_code is not null")).isZero();
    }

    // ---------- müşteri grupları
    @Test
    void groupPromotionsApplyOnlyToApprovedUnexpiredMembers() throws Exception {
        studentsOnly(percentPromo("Öğrenci " + s, null, 30, false));
        UUID v = variant(20, 10000);

        quote(guest(addAsGuest(v, 1)), null).andExpect(jsonPath("$.quote.totals.discountMinor").value(0)); // misafir

        Account a = registerCustomer();
        addToCart(a.session(), v, 1);
        quote(a.session(), null).andExpect(jsonPath("$.quote.totals.discountMinor").value(0));              // üye değil

        membership(a.id(), "now() + interval '30 days'");
        quote(a.session(), null).andExpect(jsonPath("$.quote.totals.discountMinor").value(3000));            // onaylı üye

        jdbc.update("update customer_group_memberships set valid_until = now() - interval '1 day' where customer_id = ?", a.id());
        quote(a.session(), null).andExpect(jsonPath("$.quote.totals.discountMinor").value(0));              // süresi dolmuş

        jdbc.update("update customer_group_memberships set valid_until = now() + interval '30 days', status = 'REVOKED' where customer_id = ?", a.id());
        quote(a.session(), null).andExpect(jsonPath("$.quote.totals.discountMinor").value(0));              // iptal edilmiş
    }

    @Test
    void aGroupCouponNeedsALoginAndMembership() throws Exception {
        studentsOnly(percentPromo("Öğrenci kuponu " + s, "GRP" + s, 20, false));
        UUID v = variant(10, 10000);

        quote(guest(addAsGuest(v, 1)), "GRP" + s).andExpect(jsonPath("$.coupon.reason").value("LOGIN_REQUIRED"));
        Account a = registerCustomer();
        addToCart(a.session(), v, 1);
        quote(a.session(), "GRP" + s).andExpect(jsonPath("$.coupon.reason").value("NOT_ELIGIBLE"));
        membership(a.id(), "now() + interval '30 days'");
        quote(a.session(), "GRP" + s).andExpect(jsonPath("$.coupon.status").value("APPLIED")).andExpect(jsonPath("$.quote.totals.discountMinor").value(2000));
    }

    // ---------- kullanım limitleri
    @Test
    void aPerCustomerLimitNeedsALoginAndACancelledOrderFreesTheUse() throws Exception {
        UUID promotion = percentPromo("Bir kez " + s, "ONE" + s, 10, false);
        jdbc.update("update promotions set usage_limit_per_customer = 1 where id = ?", promotion);
        UUID v = variant(10, 10000);

        quote(guest(addAsGuest(v, 1)), "ONE" + s).andExpect(jsonPath("$.coupon.reason").value("LOGIN_REQUIRED"));

        Account a = registerCustomer();
        String number = customerOrder(a, v, 1, "ONE" + s);
        assertThat(count("select count(*) from promotion_redemptions where promotion_id = ? and customer_id = ?", promotion, a.id())).isEqualTo(1);

        addToCart(a.session(), v, 1);
        quote(a.session(), "ONE" + s).andExpect(jsonPath("$.coupon.reason").value("LIMIT_REACHED"));

        mvc.perform(post("/api/v1/me/orders/" + number + "/cancel").with(csrf()).cookie(a.session())).andExpect(status().isOk());
        quote(a.session(), "ONE" + s).andExpect(jsonPath("$.coupon.status").value("APPLIED")); // iptal edilen siparişin hakkı geri döndü
    }

    @Test
    void aSingleUseCouponIsRedeemedByExactlyOneOfTwoConcurrentOrders() throws Exception {
        UUID promotion = percentPromo("Tek kullanım " + s, "TEK" + s, 10, false);
        jdbc.update("update promotions set usage_limit_total = 1 where id = ?", promotion);
        UUID v = variant(10, 10000);
        Basket b1 = guestBasket(v, 1, "TEK" + s); // iki oturum da kupon hâlâ geçerliyken açılır
        Basket b2 = guestBasket(v, 1, "TEK" + s);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (Basket b : List.of(b1, b2)) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    checkout.confirm(new CheckoutContext(null, b.key()), UUID.fromString(b.sessionId()));
                    return true;
                } catch (ApiException e) {
                    assertThat(e.code()).isEqualTo("PRICE_CHANGED");
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> f : futures) {
            succeeded += f.get() ? 1 : 0;
        }
        pool.shutdown();

        assertThat(succeeded).isEqualTo(1);
        assertThat(count("select count(*) from promotion_redemptions where promotion_id = ?", promotion)).isEqualTo(1);
        assertThat(count("select count(*) from orders where checkout_session_id in (?, ?)", UUID.fromString(b1.sessionId()), UUID.fromString(b2.sessionId()))).isEqualTo(1);
        assertThat(reserved(v)).isEqualTo(1); // kaybeden işlemde stok rezervasyonu da geri alındı
    }

    @Test
    void aPromotionThatEndsAfterTheQuoteBlocksTheOrder() throws Exception {
        UUID promotion = percentPromo("Biten " + s, null, 25, false);
        UUID v = variant(10, 10000);
        Basket b = guestBasket(v, 1, null);
        jdbc.update("update promotions set is_active = false where id = ?", promotion);

        confirm(b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRICE_CHANGED"));
        assertThat(count("select count(*) from orders where checkout_session_id = ?", UUID.fromString(b.sessionId()))).isZero();
        assertThat(reserved(v)).isZero();
    }

    // ---------- sipariş anlık görüntüsü
    @Test
    void theOrderKeepsItsDiscountBreakdownEvenWhenThePromotionChangesLater() throws Exception {
        UUID promotion = percentPromo("Otomatik " + s, null, 25, false);
        UUID v = variant(10, 20000);
        Basket b = guestBasket(v, 1, null);

        MvcResult r = confirm(b).andExpect(status().isCreated())
            .andExpect(jsonPath("$.order.items[0].unitPriceMinor").value(20000))
            .andExpect(jsonPath("$.order.items[0].discountMinor").value(5000))
            .andExpect(jsonPath("$.order.items[0].lineTotalMinor").value(15000))
            .andExpect(jsonPath("$.order.discounts[0].name").value("Otomatik " + s))
            .andExpect(jsonPath("$.order.discounts[0].discountMinor").value(5000))
            .andExpect(jsonPath("$.order.totals.discountMinor").value(5000))
            .andExpect(jsonPath("$.order.totals.totalMinor").value(20990)).andReturn();
        String number = body(r).get("order").get("orderNumber").asText();
        String token = body(r).get("guestAccessToken").asText();

        assertThat(count("select count(*) from order_discounts where order_id = (select id from orders where order_number = ?)", number)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select discount_minor from promotion_redemptions where promotion_id = ?", Long.class, promotion)).isEqualTo(5000L);

        SimpleMailMessage email = mailFor("misafir@example.com", number);
        assertThat(email).isNotNull();
        assertThat(email.getText()).contains("200,00 TL").contains("İndirim (Otomatik " + s + "): -50,00 TL").contains("209,90 TL");

        jdbc.update("update promotions set percent_bps = 9000, name = 'Tamamen değişti', is_active = false where id = ?", promotion);
        mvc.perform(post("/api/v1/orders/lookup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderNumber\":\"" + number + "\",\"token\":\"" + token + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].discountMinor").value(5000))
            .andExpect(jsonPath("$.discounts[0].name").value("Otomatik " + s))
            .andExpect(jsonPath("$.totals.totalMinor").value(20990));

        assertThatThrownBy(() -> jdbc.update("update order_items set discount_minor = discount_minor + 1 where order_id = "
            + "(select id from orders where order_number = ?)", number)).isInstanceOf(DataIntegrityViolationException.class);
    }
}
