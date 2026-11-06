package com.commerce.platform;

import com.commerce.platform.catalog.domain.*;
import com.commerce.platform.checkout.application.CheckoutContext;
import com.commerce.platform.checkout.application.CheckoutService;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.notifications.infrastructure.OutboxWorker;
import com.commerce.platform.orders.application.OrderService;
import com.commerce.platform.shared.ApiException;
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
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class OrderIT {

    private static final String CONSENT = ",\"distanceSalesAccepted\":true,\"distanceSalesVersion\":\"draft-1\"";

    private String saved(String addressId) {
        return "{\"savedAddressId\":\"" + addressId + "\"" + CONSENT + "}";
    }
    private static final String SESSIONS = "/api/v1/checkout/sessions";
    private static final String NUMBER = "SP-\\d{4}-\\d{6,}";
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
    @Autowired OrderService orderService;
    @Autowired OutboxWorker worker;
    @Autowired CapturingMailConfig.CapturingMailSender mail;

    record Account(UUID id, String email, Cookie session) {}
    record Basket(String key, String sessionId) {}

    UUID warehouseId;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from promotion_redemptions");
        jdbc.update("delete from promotion_targets");
        jdbc.update("delete from promotion_groups");
        jdbc.update("delete from promotions");
        jdbc.update("delete from shipping_methods");
        method("ARAS_STD", "ARAS", 5990, 50000L, 10);
        String s = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        warehouseId = warehouses.save(new Warehouse("O" + s, "Depo " + s, "İstanbul", null)).getId();
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 50) {
            // önceki testlerden kalan bekleyen e-postaları boşalt: sayımlar yalnızca bu testin e-postalarına bağlı olsun
        }
        mail.sent.clear();
    }

    // ---------- yardımcılar
    private void method(String code, String carrier, long fee, Long threshold, int sort) {
        jdbc.update("""
            insert into shipping_methods (id, code, name, carrier_code, base_fee_minor, free_threshold_minor,
                tax_rate_percent, estimated_days_min, estimated_days_max, sort_order, is_active, is_default)
            values (?, ?, ?, ?, ?, ?, 20, 1, 3, ?, true, false)""", UUID.randomUUID(), code, code + " Standart", carrier, fee, threshold, sort);
    }

    private UUID variant(int onHand, long priceMinor) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Product p = new Product("Sipariş Ürünü " + s, "siparis-" + s, null, null);
        p.update(p.getName(), p.getSlug(), null, null, ProductStatus.ACTIVE);
        p = products.save(p);
        UUID id = variants.save(new ProductVariant(p.getId(), "OR-" + s, "Varyant " + s, Map.of("renk", "Mavi"), priceMinor, null,
            new BigDecimal("20"), null, null)).getId();
        if (onHand > 0) {
            jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
                UUID.randomUUID(), id, warehouseId, onHand);
        }
        return id;
    }

    private int reserved(UUID variantId) {
        return jdbc.queryForObject("select coalesce(sum(reserved), 0) from inventory_items where variant_id = ?", Integer.class, variantId);
    }

    private int ordersOf(String sessionId) {
        return jdbc.queryForObject("select count(*) from orders where checkout_session_id = ?", Integer.class, UUID.fromString(sessionId));
    }

    private String cookieValue(MvcResult r, String name) {
        return r.getResponse().getHeaders("Set-Cookie").stream()
            .filter(h -> h.startsWith(name + "=")).map(h -> h.substring(name.length() + 1, h.indexOf(';'))).findFirst().orElse(null);
    }

    private Cookie guest(String key) {
        return new Cookie("CART_KEY", key);
    }

    private String addAsGuest(UUID variantId, int qty) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/cart/items").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variantId + "\",\"quantity\":" + qty + "}")).andExpect(status().isOk()).andReturn();
        return cookieValue(r, "CART_KEY");
    }

    private String guestBody() {
        return "{\"email\":\"misafir@example.com\",\"shippingAddress\":" + ADDRESS + CONSENT + "}";
    }

    private Basket guestBasket(UUID variantId, int qty) throws Exception {
        String key = addAsGuest(variantId, qty);
        MvcResult r = mvc.perform(post(SESSIONS).with(csrf()).cookie(guest(key)).contentType(MediaType.APPLICATION_JSON)
            .content(guestBody())).andExpect(status().isCreated()).andReturn();
        return new Basket(key, json.readTree(r.getResponse().getContentAsString()).get("id").asText());
    }

    private ResultActions confirm(Basket b) throws Exception {
        return mvc.perform(post(SESSIONS + "/" + b.sessionId() + "/confirm").with(csrf()).cookie(guest(b.key())));
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    private ResultActions lookup(String number, String token) throws Exception {
        return mvc.perform(post("/api/v1/orders/lookup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + number + "\",\"token\":\"" + token + "\"}"));
    }

    private ResultActions cancelAsGuest(String number, String token) throws Exception {
        return mvc.perform(post("/api/v1/orders/cancel").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + number + "\",\"token\":\"" + token + "\"}"));
    }

    private SimpleMailMessage mailFor(String recipient, String subjectPart) {
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 20) {
            // kuyruk boşalana kadar
        }
        return mail.sent.stream().filter(m -> recipient.equals(m.getTo()[0]) && m.getSubject().contains(subjectPart))
            .reduce((a, b) -> b).orElse(null);
    }

    private Account registerCustomer() throws Exception {
        String email = "o-" + UUID.randomUUID() + "@example.com";
        String reg = """
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}""".formatted(email);
        MvcResult r = mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(reg))
            .andExpect(status().isCreated()).andReturn();
        return new Account(UUID.fromString(body(r).get("id").asText()), email, r.getResponse().getCookie("CUSTOMER_SESSION"));
    }

    private String customerOrder(Account who, UUID variantId, int qty) throws Exception {
        String address = """
            {"label":"Ev","recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
             "addressLine":"Moda Cad. No:1 D:2","postalCode":"34710","makeDefault":false}""";
        String addressId = body(mvc.perform(post("/api/v1/me/addresses").with(csrf()).cookie(who.session())
            .contentType(MediaType.APPLICATION_JSON).content(address)).andExpect(status().isCreated()).andReturn()).get("id").asText();
        mvc.perform(post("/api/v1/cart/items").with(csrf()).cookie(who.session()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variantId + "\",\"quantity\":" + qty + "}")).andExpect(status().isOk());
        String sessionId = body(mvc.perform(post(SESSIONS).with(csrf()).cookie(who.session()).contentType(MediaType.APPLICATION_JSON)
            .content(saved(addressId))).andExpect(status().isCreated()).andReturn()).get("id").asText();
        MvcResult r = mvc.perform(post(SESSIONS + "/" + sessionId + "/confirm").with(csrf()).cookie(who.session()))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.guestAccessToken").doesNotExist()).andReturn();
        return body(r).get("order").get("orderNumber").asText();
    }

    // ---------- oluşturma
    @Test
    void guestConfirmCreatesTheOrderReservesStockConsumesTheCartAndEmailsTheLink() throws Exception {
        UUID v = variant(10, 19990);
        Basket b = guestBasket(v, 2);

        MvcResult r = confirm(b).andExpect(status().isCreated())
            .andExpect(jsonPath("$.order.status").value("PENDING_PAYMENT"))
            .andExpect(jsonPath("$.order.orderNumber").value(matchesPattern(NUMBER)))
            .andExpect(jsonPath("$.order.items[0].quantity").value(2))
            .andExpect(jsonPath("$.order.items[0].unitPriceMinor").value(19990))
            .andExpect(jsonPath("$.order.items[0].attributes.renk").value("Mavi"))
            .andExpect(jsonPath("$.order.totals.totalMinor").value(45970))
            .andExpect(jsonPath("$.order.totals.taxIncludedMinor").value(7661))
            .andExpect(jsonPath("$.order.shipping.carrierCode").value("ARAS"))
            .andExpect(jsonPath("$.order.cancellable").value(true))
            .andExpect(jsonPath("$.order.paymentDeadline").exists())
            .andExpect(jsonPath("$.guestAccessToken").value(matchesPattern("^[A-Za-z0-9_-]{43}$"))).andReturn();
        String number = body(r).get("order").get("orderNumber").asText();
        String token = body(r).get("guestAccessToken").asText();

        assertThat(reserved(v)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from order_status_history where order_id = (select id from orders where order_number = ?)",
            Integer.class, number)).isEqualTo(1);
        mvc.perform(get("/api/v1/cart").cookie(guest(b.key()))).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get(SESSIONS + "/" + b.sessionId()).cookie(guest(b.key()))).andExpect(jsonPath("$.status").value("PROCESSING"));

        SimpleMailMessage email = mailFor("misafir@example.com", number);
        assertThat(email).isNotNull();
        assertThat(email.getText()).contains(number).contains("#token=" + token).contains("459,70 TL");
        assertThat(jdbc.queryForObject("select count(*) from order_access_tokens where token_hash = ?", Integer.class, token)).isZero(); // düz anahtar saklanmaz
    }

    @Test
    void confirmingTwiceReturnsTheSameOrderWithoutReservingAgain() throws Exception {
        UUID v = variant(10, 10000);
        Basket b = guestBasket(v, 1);
        MvcResult first = confirm(b).andExpect(status().isCreated()).andReturn();
        MvcResult second = confirm(b).andExpect(status().isOk()).andReturn();

        String number = body(first).get("order").get("orderNumber").asText();
        assertThat(body(second).get("order").get("orderNumber").asText()).isEqualTo(number);
        String token1 = body(first).get("guestAccessToken").asText();
        String token2 = body(second).get("guestAccessToken").asText();
        assertThat(token2).isNotEqualTo(token1);
        assertThat(ordersOf(b.sessionId())).isEqualTo(1);
        assertThat(reserved(v)).isEqualTo(1);
        lookup(number, token1).andExpect(status().isOk());
        lookup(number, token2).andExpect(status().isOk());
    }

    @Test
    void concurrentConfirmationsOfTheSameSessionCreateExactlyOneOrder() throws Exception {
        UUID v = variant(10, 10000);
        Basket b = guestBasket(v, 2);
        CheckoutContext ctx = new CheckoutContext(null, b.key());

        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CheckoutService.ConfirmResult>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return checkout.confirm(ctx, UUID.fromString(b.sessionId()));
            }));
        }
        start.countDown();
        int created = 0;
        String number = null;
        for (Future<CheckoutService.ConfirmResult> f : futures) {
            CheckoutService.ConfirmResult result = f.get();
            created += result.created() ? 1 : 0;
            number = number == null ? result.order().orderNumber() : number;
            assertThat(result.order().orderNumber()).isEqualTo(number);
        }
        pool.shutdown();

        assertThat(created).isEqualTo(1);
        assertThat(ordersOf(b.sessionId())).isEqualTo(1);
        assertThat(reserved(v)).isEqualTo(2);
    }

    @Test
    void theLastItemGoesToExactlyOneOfTwoConcurrentCheckouts() throws Exception {
        UUID v = variant(1, 10000);
        Basket b1 = guestBasket(v, 1);
        Basket b2 = guestBasket(v, 1);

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
                    assertThat(e.code()).isEqualTo("INSUFFICIENT_STOCK");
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
        assertThat(ordersOf(b1.sessionId()) + ordersOf(b2.sessionId())).isEqualTo(1);
        assertThat(reserved(v)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from order_items where variant_id = ?", Integer.class, v)).isEqualTo(1);
        // Kaybeden oturum hâlâ teklifli: hiçbir şey kalıcı değişmedi.
        assertThat(jdbc.queryForObject("select count(*) from checkout_sessions where id in (?, ?) and status = 'QUOTED'", Integer.class,
            UUID.fromString(b1.sessionId()), UUID.fromString(b2.sessionId()))).isEqualTo(1);
    }

    // ---------- doğrulama hataları (hiçbirinde sipariş oluşmaz)
    @Test
    void aPriceChangeAfterTheQuoteIsRejectedAndTheNewQuoteWorks() throws Exception {
        UUID v = variant(10, 10000);
        Basket b = guestBasket(v, 1);
        jdbc.update("update product_variants set price_minor = 20000 where id = ?", v);

        confirm(b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRICE_CHANGED"));
        assertThat(ordersOf(b.sessionId())).isZero();
        assertThat(reserved(v)).isZero();

        String fresh = body(mvc.perform(post(SESSIONS).with(csrf()).cookie(guest(b.key())).contentType(MediaType.APPLICATION_JSON)
            .content(guestBody())).andExpect(status().isCreated()).andReturn()).get("id").asText();
        mvc.perform(post(SESSIONS + "/" + fresh + "/confirm").with(csrf()).cookie(guest(b.key()))).andExpect(status().isCreated())
            .andExpect(jsonPath("$.order.items[0].unitPriceMinor").value(20000));
    }

    @Test
    void stockThatDisappearedAfterTheQuoteIsReportedPerSku() throws Exception {
        UUID v = variant(5, 10000);
        Basket b = guestBasket(v, 3);
        jdbc.update("update inventory_items set on_hand = 1 where variant_id = ?", v);

        confirm(b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
            .andExpect(jsonPath("$.fieldErrors").exists());
        assertThat(ordersOf(b.sessionId())).isZero();
        assertThat(reserved(v)).isZero();
        assertThat(jdbc.queryForObject("select status from checkout_sessions where id = ?", String.class, UUID.fromString(b.sessionId())))
            .isEqualTo("QUOTED");
    }

    @Test
    void aProductThatLeftTheStoreAfterTheQuoteBlocksTheOrder() throws Exception {
        UUID v = variant(5, 10000);
        Basket b = guestBasket(v, 1);
        jdbc.update("update products set status = 'ARCHIVED' where id = (select product_id from product_variants where id = ?)", v);
        confirm(b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ITEM_UNAVAILABLE"));
        assertThat(ordersOf(b.sessionId())).isZero();
    }

    @Test
    void anExpiredQuoteCannotBeConfirmed() throws Exception {
        UUID v = variant(5, 10000);
        Basket b = guestBasket(v, 1);
        jdbc.update("update checkout_sessions set expires_at = now() - interval '1 minute' where id = ?", UUID.fromString(b.sessionId()));
        confirm(b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("QUOTE_EXPIRED"));
        assertThat(ordersOf(b.sessionId())).isZero();
        assertThat(reserved(v)).isZero();
    }

    @Test
    void onlyTheOwnerCanConfirmAndWritesNeedCsrf() throws Exception {
        UUID v = variant(5, 10000);
        Basket b = guestBasket(v, 1);
        String other = addAsGuest(variant(5, 1000), 1);

        mvc.perform(post(SESSIONS + "/" + b.sessionId() + "/confirm").with(csrf()).cookie(guest(other))).andExpect(status().isNotFound());
        mvc.perform(post(SESSIONS + "/" + b.sessionId() + "/confirm").with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post(SESSIONS + "/" + b.sessionId() + "/confirm").cookie(guest(b.key()))).andExpect(status().isForbidden());
        assertThat(ordersOf(b.sessionId())).isZero();
    }

    // ---------- sipariş numarası, anlık görüntü, veritabanı değişmezleri
    @Test
    void orderNumbersAreUniqueAndEachOrderKeepsItsOwnSnapshot() throws Exception {
        UUID v = variant(10, 10000);
        MvcResult first = confirm(guestBasket(v, 1)).andExpect(status().isCreated()).andReturn();
        MvcResult second = confirm(guestBasket(v, 1)).andExpect(status().isCreated()).andReturn();
        String n1 = body(first).get("order").get("orderNumber").asText();
        String n2 = body(second).get("order").get("orderNumber").asText();
        assertThat(n1).isNotEqualTo(n2).matches(NUMBER);
        assertThat(n2).matches(NUMBER);

        // Sonradan ürün, fiyat ve kargo değişse de sipariş değişmez.
        String name = body(first).get("order").get("items").get(0).get("productName").asText();
        jdbc.update("update products set name = 'Tamamen Yeni Ad' where id = (select product_id from product_variants where id = ?)", v);
        jdbc.update("update product_variants set price_minor = 99999 where id = ?", v);
        jdbc.update("update shipping_methods set base_fee_minor = 12345");
        lookup(n1, body(first).get("guestAccessToken").asText()).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].productName").value(name))
            .andExpect(jsonPath("$.items[0].unitPriceMinor").value(10000))
            .andExpect(jsonPath("$.shipping.feeMinor").value(5990));
    }

    @Test
    void theDatabaseRefusesInconsistentTotals() throws Exception {
        MvcResult r = confirm(guestBasket(variant(10, 10000), 1)).andExpect(status().isCreated()).andReturn();
        String number = body(r).get("order").get("orderNumber").asText();
        assertThatThrownBy(() -> jdbc.update("update orders set total_minor = total_minor + 1 where order_number = ?", number))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update order_items set quantity = quantity + 1 where order_id = "
            + "(select id from orders where order_number = ?)", number)).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------- müşteri siparişleri
    @Test
    void aCustomerSeesAndCancelsOnlyOwnOrders() throws Exception {
        UUID v = variant(10, 10000);
        Account a = registerCustomer();
        Account stranger = registerCustomer();
        String number = customerOrder(a, v, 2);

        mvc.perform(get("/api/v1/me/orders").cookie(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].orderNumber").value(number))
            .andExpect(jsonPath("$.items[0].itemCount").value(2));
        mvc.perform(get("/api/v1/me/orders/" + number).cookie(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("PENDING_PAYMENT")).andExpect(jsonPath("$.contactEmail").value(a.email()));
        mvc.perform(get("/api/v1/me/orders").cookie(stranger.session())).andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/v1/me/orders/" + number).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/me/orders/" + number + "/cancel").with(csrf()).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/me/orders")).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("select customer_id from orders where order_number = ?", UUID.class, number)).isEqualTo(a.id());

        mvc.perform(post("/api/v1/me/orders/" + number + "/cancel").with(csrf()).cookie(a.session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.cancellable").value(false));
        assertThat(reserved(v)).isZero();
        mvc.perform(post("/api/v1/me/orders/" + number + "/cancel").with(csrf()).cookie(a.session())).andExpect(status().isOk()); // idempotent
    }

    // ---------- misafir sorgulama ve iptal
    @Test
    void guestLookupNeedsTheMatchingNumberAndToken() throws Exception {
        UUID v = variant(10, 10000);
        MvcResult a = confirm(guestBasket(v, 1)).andExpect(status().isCreated()).andReturn();
        MvcResult b = confirm(guestBasket(v, 1)).andExpect(status().isCreated()).andReturn();
        String numberA = body(a).get("order").get("orderNumber").asText();
        String tokenA = body(a).get("guestAccessToken").asText();
        String numberB = body(b).get("order").get("orderNumber").asText();

        lookup(numberA, tokenA).andExpect(status().isOk()).andExpect(jsonPath("$.orderNumber").value(numberA));
        lookup(numberB, tokenA).andExpect(status().isNotFound());                 // doğru anahtar, başka siparişin numarası
        lookup(numberA, "x".repeat(43)).andExpect(status().isNotFound());          // yanlış anahtar
        lookup(numberA, "kisa").andExpect(status().isNotFound());                  // bozuk biçim
        lookup("SP-2026-9999999", tokenA).andExpect(status().isNotFound());       // olmayan numara
        mvc.perform(post("/api/v1/orders/lookup").contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + numberA + "\",\"token\":\"" + tokenA + "\"}")).andExpect(status().isForbidden()); // CSRF
    }

    @Test
    void guestCancelReleasesStockWritesHistoryAndNotifies() throws Exception {
        UUID v = variant(10, 10000);
        MvcResult r = confirm(guestBasket(v, 3)).andExpect(status().isCreated()).andReturn();
        String number = body(r).get("order").get("orderNumber").asText();
        String token = body(r).get("guestAccessToken").asText();
        assertThat(reserved(v)).isEqualTo(3);

        cancelAsGuest(number, "y".repeat(43)).andExpect(status().isNotFound());
        cancelAsGuest(number, token).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        cancelAsGuest(number, token).andExpect(status().isOk()); // idempotent

        assertThat(reserved(v)).isZero();
        assertThat(jdbc.queryForObject("select cancel_reason from orders where order_number = ?", String.class, number)).isEqualTo("CUSTOMER_REQUEST");
        assertThat(jdbc.queryForObject("select count(*) from order_status_history where order_id = (select id from orders where order_number = ?)",
            Integer.class, number)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select string_agg(actor_type, ',' order by created_at) from order_status_history "
            + "where order_id = (select id from orders where order_number = ?)", String.class, number)).isEqualTo("GUEST,GUEST");
        SimpleMailMessage email = mailFor("misafir@example.com", "iptal edildi");
        assertThat(email).isNotNull();
        assertThat(email.getText()).contains(number);
        lookup(number, token).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    // ---------- ödeme zaman aşımı
    @Test
    void unpaidOrdersAreCancelledWhenTheirReservationRunsOutButStartedPaymentsAreNot() throws Exception {
        UUID v = variant(10, 10000);
        MvcResult due = confirm(guestBasket(v, 2)).andExpect(status().isCreated()).andReturn();
        MvcResult paying = confirm(guestBasket(v, 1)).andExpect(status().isCreated()).andReturn();
        MvcResult fresh = confirm(guestBasket(v, 1)).andExpect(status().isCreated()).andReturn();
        String dueNumber = body(due).get("order").get("orderNumber").asText();
        String payingNumber = body(paying).get("order").get("orderNumber").asText();
        String freshNumber = body(fresh).get("order").get("orderNumber").asText();
        assertThat(reserved(v)).isEqualTo(4);

        jdbc.update("update orders set reservation_expires_at = now() - interval '1 minute' where order_number in (?, ?)", dueNumber, payingNumber);
        jdbc.update("update orders set payment_started_at = now() where order_number = ?", payingNumber); // Faz 4'te ödeme başlatma bunu yapacak

        assertThat(orderService.autoCancelDue()).isGreaterThanOrEqualTo(1);

        assertThat(orderStatus(dueNumber)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("select cancel_reason from orders where order_number = ?", String.class, dueNumber)).isEqualTo("PAYMENT_TIMEOUT");
        assertThat(jdbc.queryForObject("select actor_type from order_status_history where order_id = (select id from orders where order_number = ?) "
            + "and to_status = 'CANCELLED'", String.class, dueNumber)).isEqualTo("SYSTEM");
        assertThat(orderStatus(payingNumber)).isEqualTo("PENDING_PAYMENT");
        assertThat(orderStatus(freshNumber)).isEqualTo("PENDING_PAYMENT");
        assertThat(reserved(v)).isEqualTo(2); // yalnızca iptal edilenin 2 adedi serbest kaldı
        assertThat(orderService.autoCancelDue()).isZero(); // tekrar çalıştırmak zararsız
    }

    @Test
    void anOrderWithAStartedPaymentCannotBeCancelledByTheCustomer() throws Exception {
        UUID v = variant(10, 10000);
        MvcResult r = confirm(guestBasket(v, 1)).andExpect(status().isCreated()).andReturn();
        String number = body(r).get("order").get("orderNumber").asText();
        String token = body(r).get("guestAccessToken").asText();
        jdbc.update("update orders set payment_started_at = now() where order_number = ?", number);

        cancelAsGuest(number, token).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_IN_PROGRESS"));
        assertThat(reserved(v)).isEqualTo(1);
        lookup(number, token).andExpect(jsonPath("$.cancellable").value(false));
    }

    private String orderStatus(String orderNumber) {
        return jdbc.queryForObject("select status from orders where order_number = ?", String.class, orderNumber);
    }

    @Test
    void theOrderRecordsTheDistanceSalesAcceptance() throws Exception {
        MvcResult r = confirm(guestBasket(variant(10, 10000), 1)).andExpect(status().isCreated()).andReturn();
        String number = body(r).get("order").get("orderNumber").asText();
        assertThat(jdbc.queryForObject("select distance_sales_version from orders where order_number = ?", String.class, number))
            .isEqualTo("draft-1");
        assertThat(jdbc.queryForObject("select distance_sales_accepted_at is not null and consent_ip is not null "
            + "from orders where order_number = ?", Boolean.class, number)).isTrue();
    }
}
