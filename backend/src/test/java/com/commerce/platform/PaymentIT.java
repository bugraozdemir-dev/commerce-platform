package com.commerce.platform;

import com.commerce.platform.catalog.domain.*;
import com.commerce.platform.inventory.StockReservations;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.notifications.infrastructure.OutboxWorker;
import com.commerce.platform.orders.application.OrderService;
import com.commerce.platform.payments.application.PaymentService;
import com.commerce.platform.payments.domain.PaymentProvider.EventType;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.Behavior;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.Delivery;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Instant;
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
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class PaymentIT {

    private static final String SESSIONS = "/api/v1/checkout/sessions";
    private static final String WEBHOOK = "/api/v1/payments/webhooks/sandbox";
    private static final String CONSENT = ",\"distanceSalesAccepted\":true,\"distanceSalesVersion\":\"draft-1\"";
    private static final String ADDRESS = """
        {"recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
         "neighborhood":"Caferağa","addressLine":"Moda Cad. No:1 D:2","postalCode":"34710"}""";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;
    @Autowired WarehouseRepository warehouses;
    @Autowired PaymentService payments;
    @Autowired OrderService orderService;
    @Autowired StockReservations reservations;
    @Autowired OutboxWorker worker;
    @Autowired CapturingMailConfig.CapturingMailSender mail;
    @Autowired SandboxPaymentProvider sandbox;

    record Order(String number, String token, UUID id, long total) {}
    record CustomerOrder(Cookie session, String number, UUID id, long total) {}

    UUID warehouseId;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from promotion_redemptions");
        jdbc.update("delete from promotion_targets");
        jdbc.update("delete from promotion_groups");
        jdbc.update("delete from promotions");
        jdbc.update("delete from shipping_methods");
        jdbc.update("""
            insert into shipping_methods (id, code, name, carrier_code, base_fee_minor, free_threshold_minor,
                tax_rate_percent, estimated_days_min, estimated_days_max, sort_order, is_active, is_default)
            values (?, 'ARAS_STD', 'ARAS_STD Standart', 'ARAS', 5990, 50000, 20, 1, 3, 10, true, false)""", UUID.randomUUID());
        String s = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        warehouseId = warehouses.save(new Warehouse("Y" + s, "Depo " + s, "İstanbul", null)).getId();
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 50) {
            // önceki testlerden kalan bekleyen e-postaları boşalt: sayımlar yalnızca bu testin e-postalarına bağlı olsun
        }
        mail.sent.clear();
        sandbox.reset();
    }

    // ---------- sipariş kurulumu
    private UUID variant(int onHand, long priceMinor) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Product p = new Product("Ödeme Ürünü " + s, "odeme-" + s, null, null);
        p.update(p.getName(), p.getSlug(), null, null, ProductStatus.ACTIVE);
        p = products.save(p);
        UUID id = variants.save(new ProductVariant(p.getId(), "PY-" + s, "Varyant " + s, Map.of(), priceMinor, null,
            new BigDecimal("20"), null, null)).getId();
        jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
            UUID.randomUUID(), id, warehouseId, onHand);
        return id;
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    private Order placeOrder(long priceMinor, int qty) throws Exception {
        UUID v = variant(50, priceMinor);
        MvcResult add = mvc.perform(post("/api/v1/cart/items").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + v + "\",\"quantity\":" + qty + "}")).andExpect(status().isOk()).andReturn();
        String key = add.getResponse().getHeaders("Set-Cookie").stream().filter(h -> h.startsWith("CART_KEY="))
            .map(h -> h.substring(9, h.indexOf(';'))).findFirst().orElseThrow();
        Cookie cart = new Cookie("CART_KEY", key);
        String sessionId = body(mvc.perform(post(SESSIONS).with(csrf()).cookie(cart).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"misafir@example.com\",\"shippingAddress\":" + ADDRESS + CONSENT + "}"))
            .andExpect(status().isCreated()).andReturn()).get("id").asText();
        JsonNode n = body(mvc.perform(post(SESSIONS + "/" + sessionId + "/confirm").with(csrf()).cookie(cart))
            .andExpect(status().isCreated()).andReturn());
        JsonNode order = n.get("order");
        return new Order(order.get("orderNumber").asText(), n.get("guestAccessToken").asText(),
            UUID.fromString(order.get("id").asText()), order.get("totals").get("totalMinor").asLong());
    }

    private CustomerOrder customerOrder() throws Exception {
        String email = "pay-" + UUID.randomUUID() + "@example.com";
        MvcResult reg = mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}""".formatted(email)))
            .andExpect(status().isCreated()).andReturn();
        Cookie session = reg.getResponse().getCookie("CUSTOMER_SESSION");
        String addressId = body(mvc.perform(post("/api/v1/me/addresses").with(csrf()).cookie(session).contentType(MediaType.APPLICATION_JSON)
                .content("""
                {"label":"Ev","recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
                 "addressLine":"Moda Cad. No:1 D:2","postalCode":"34710","makeDefault":false}"""))
            .andExpect(status().isCreated()).andReturn()).get("id").asText();
        mvc.perform(post("/api/v1/cart/items").with(csrf()).cookie(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variant(50, 10000) + "\",\"quantity\":1}")).andExpect(status().isOk());
        String sessionId = body(mvc.perform(post(SESSIONS).with(csrf()).cookie(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"savedAddressId\":\"" + addressId + "\"" + CONSENT + "}")).andExpect(status().isCreated()).andReturn()).get("id").asText();
        JsonNode order = body(mvc.perform(post(SESSIONS + "/" + sessionId + "/confirm").with(csrf()).cookie(session))
            .andExpect(status().isCreated()).andReturn()).get("order");
        return new CustomerOrder(session, order.get("orderNumber").asText(), UUID.fromString(order.get("id").asText()),
            order.get("totals").get("totalMinor").asLong());
    }

    // ---------- istek yardımcıları
    private static String key() {
        return UUID.randomUUID().toString();
    }

    private static String evt() {
        return "evt-" + UUID.randomUUID();
    }

    private String ref(Order o) {
        return "{\"orderNumber\":\"" + o.number() + "\",\"token\":\"" + o.token() + "\"}";
    }

    private ResultActions pay(Order o, String idempotencyKey) throws Exception {
        var request = post("/api/v1/orders/payments").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(ref(o));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mvc.perform(request);
    }

    private ResultActions lookup(Order o) throws Exception {
        return mvc.perform(post("/api/v1/orders/lookup").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(ref(o)));
    }

    private ResultActions hook(Delivery d) throws Exception {
        // CSRF belirteci YOK: webhook sağlayıcının sunucusundan gelir, kimlik doğrulama imzadır.
        return mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(d.body())
            .header("X-Sandbox-Timestamp", d.timestamp()).header("X-Sandbox-Signature", d.signature()));
    }

    private Delivery event(String eventId, EventType type, UUID paymentId, long amountMinor) {
        return sandbox.delivery(eventId, type, paymentId, sandbox.referenceOf(paymentId).orElse("sbx_bilinmiyor"), amountMinor, "TRY");
    }

    // ---------- veritabanı yardımcıları
    private UUID paymentOf(UUID orderId) {
        return jdbc.queryForObject("select id from payments where order_id = ? order by created_at desc limit 1", UUID.class, orderId);
    }

    private String paymentStatus(UUID paymentId) {
        return jdbc.queryForObject("select status from payments where id = ?", String.class, paymentId);
    }

    private String review(UUID paymentId) {
        return jdbc.queryForObject("select review_reason from payments where id = ?", String.class, paymentId);
    }

    private String orderStatus(UUID orderId) {
        return jdbc.queryForObject("select status from orders where id = ?", String.class, orderId);
    }

    private boolean paymentStarted(UUID orderId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select payment_started_at is not null from orders where id = ?", Boolean.class, orderId));
    }

    private boolean onHold(UUID orderId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select coalesce(bool_or(on_hold), false) from stock_reservations where reference_id = ?",
            Boolean.class, orderId));
    }

    private String reservationStatus(UUID orderId) {
        return jdbc.queryForObject("select string_agg(distinct status, ',') from stock_reservations where reference_id = ?", String.class, orderId);
    }

    private int events(String eventId) {
        return jdbc.queryForObject("select count(*) from payment_events where provider_event_id = ?", Integer.class, eventId);
    }

    private int historyRows(UUID orderId) {
        return jdbc.queryForObject("select count(*) from order_status_history where order_id = ?", Integer.class, orderId);
    }

    private int emailsTo(String recipient, String subjectPart) {
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 20) {
            // kuyruk boşalana kadar
        }
        return (int) mail.sent.stream().filter(m -> recipient.equals(m.getTo()[0]) && m.getSubject().contains(subjectPart)).count();
    }

    // ---------- başarılı ve başarısız ödemeler
    @Test
    void aSuccessfulPaymentConfirmsTheOrderCommitsTheStockAndEmails() throws Exception {
        Order o = placeOrder(19990, 2);
        pay(o, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"))
            .andExpect(jsonPath("$.redirectUrl").isNotEmpty()).andExpect(jsonPath("$.amountMinor").value(o.total()))
            .andExpect(jsonPath("$.currency").value("TRY"));
        UUID paymentId = paymentOf(o.id());
        assertThat(paymentStarted(o.id())).isTrue();
        assertThat(onHold(o.id())).isTrue();

        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("APPLIED"));

        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        assertThat(reservationStatus(o.id())).isEqualTo("COMMITTED");
        assertThat(historyRows(o.id())).isEqualTo(2);
        assertThat(jdbc.queryForObject("select needs_review from payments where id = ?", Boolean.class, paymentId)).isFalse();
        assertThat(emailsTo("misafir@example.com", "Ödemeniz alındı")).isEqualTo(1);
        lookup(o).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED")).andExpect(jsonPath("$.cancellable").value(false));
    }

    @Test
    void aDeclinedPaymentFreesTheHoldAndTheCustomerCanRetry() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID first = paymentOf(o.id());

        hook(event(evt(), EventType.FAILED, first, o.total())).andExpect(status().isOk());
        assertThat(paymentStatus(first)).isEqualTo("FAILED");
        assertThat(orderStatus(o.id())).isEqualTo("PENDING_PAYMENT");
        assertThat(paymentStarted(o.id())).isFalse();
        assertThat(onHold(o.id())).isFalse();
        assertThat(reservationStatus(o.id())).isEqualTo("ACTIVE");

        pay(o, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
        UUID second = paymentOf(o.id());
        assertThat(second).isNotEqualTo(first);
        hook(event(evt(), EventType.SUCCEEDED, second, o.total())).andExpect(status().isOk());
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
    }

    @Test
    void aProviderRejectionAtCreationFailsThePaymentAndAllowsARetry() throws Exception {
        Order o = placeOrder(10000, 1);
        sandbox.behaveNext(Behavior.REJECT);
        pay(o, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("FAILED"))
            .andExpect(jsonPath("$.failureCode").value("CARD_NOT_SUPPORTED")).andExpect(jsonPath("$.retryable").value(true))
            .andExpect(jsonPath("$.redirectUrl").doesNotExist());
        assertThat(paymentStarted(o.id())).isFalse();
        assertThat(onHold(o.id())).isFalse();

        pay(o, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void aCancelledPaymentBehavesLikeAFailedOne() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        hook(event(evt(), EventType.CANCELLED, paymentId, o.total())).andExpect(status().isOk());
        assertThat(paymentStatus(paymentId)).isEqualTo("CANCELLED");
        assertThat(orderStatus(o.id())).isEqualTo("PENDING_PAYMENT");
        assertThat(onHold(o.id())).isFalse();
    }

    // ---------- belirsiz sonuçlar (zaman aşımı) ve idempotency
    @Test
    void aTimeoutAfterTheProviderCreatedThePaymentKeepsItInitiatedAndResumesWithoutASecondCharge() throws Exception {
        Order o = placeOrder(10000, 1);
        String key = key();
        sandbox.behaveNext(Behavior.TIMEOUT_AFTER_CREATE);

        pay(o, key).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("INITIATED"));
        UUID paymentId = paymentOf(o.id());
        assertThat(paymentStarted(o.id())).isTrue();                 // stok ve sipariş korunur
        assertThat(onHold(o.id())).isTrue();
        assertThat(sandbox.paymentCount()).isEqualTo(1);

        pay(o, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_IN_PROGRESS")); // belirsizken ikinci tahsilat yok
        assertThat(sandbox.paymentCount()).isEqualTo(1);

        pay(o, key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.id").value(paymentId.toString()));
        assertThat(sandbox.paymentCount()).isEqualTo(1);             // sağlayıcı aynı ödemeyi döndü, yenisini açmadı
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id = ?", Integer.class, o.id())).isEqualTo(1);
    }

    @Test
    void aTimeoutBeforeTheRequestReachedTheProviderIsRetriedWithTheSameKey() throws Exception {
        Order o = placeOrder(10000, 1);
        String key = key();
        sandbox.behaveNext(Behavior.TIMEOUT_BEFORE_CREATE);

        pay(o, key).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("INITIATED"));
        assertThat(sandbox.paymentCount()).isZero();
        pay(o, key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(sandbox.paymentCount()).isEqualTo(1);
    }

    @Test
    void thePaymentSucceedsEvenWhenTheCreateResponseIsLost() throws Exception {
        Order o = placeOrder(10000, 1);
        String key = key();
        sandbox.behaveNext(Behavior.TIMEOUT_AFTER_CREATE);
        pay(o, key).andExpect(status().isAccepted());
        UUID paymentId = paymentOf(o.id());
        assertThat(jdbc.queryForObject("select provider_reference from payments where id = ?", String.class, paymentId)).isNull();

        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("APPLIED"));

        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("select provider_reference from payments where id = ?", String.class, paymentId))
            .isEqualTo(sandbox.referenceOf(paymentId).orElseThrow());
        // Müşteri aynı anahtarla tekrar sorarsa sağlayıcıya gidilmeden sonuç döner:
        pay(o, key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        assertThat(sandbox.paymentCount()).isEqualTo(1);
    }

    @Test
    void theSameIdempotencyKeyReturnsTheSamePayment() throws Exception {
        Order o = placeOrder(10000, 1);
        String key = key();
        pay(o, key).andExpect(status().isCreated());
        pay(o, key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id = ?", Integer.class, o.id())).isEqualTo(1);
        assertThat(sandbox.paymentCount()).isEqualTo(1);
    }

    // ---------- webhook güvenliği ve tekrarları
    @Test
    void aDuplicateWebhookIsNotProcessedTwice() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        String eventId = evt();
        Delivery delivery = event(eventId, EventType.SUCCEEDED, paymentId, o.total());

        hook(delivery).andExpect(jsonPath("$.result").value("APPLIED"));
        hook(delivery).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("DUPLICATE"));

        assertThat(events(eventId)).isEqualTo(1);
        assertThat(historyRows(o.id())).isEqualTo(2);
        assertThat(emailsTo("misafir@example.com", "Ödemeniz alındı")).isEqualTo(1);
    }

    @Test
    void theSameResultUnderANewEventIdChangesNothing() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(jsonPath("$.result").value("APPLIED"));
        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(historyRows(o.id())).isEqualTo(2);
        assertThat(jdbc.queryForObject("select needs_review from payments where id = ?", Boolean.class, paymentId)).isFalse();
    }

    @Test
    void webhooksWithBadSignaturesAreRejectedAndLeaveNoTrace() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        String eventId = evt();
        Delivery good = event(eventId, EventType.SUCCEEDED, paymentId, o.total());

        // gövde imzadan sonra değiştirildi
        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(good.body().replace("SUCCEEDED", "FAILED"))
                .header("X-Sandbox-Timestamp", good.timestamp()).header("X-Sandbox-Signature", good.signature()))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));
        // yanlış imza
        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(good.body())
            .header("X-Sandbox-Timestamp", good.timestamp()).header("X-Sandbox-Signature", "0".repeat(64))).andExpect(status().isUnauthorized());
        // başlıklar yok
        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(good.body())).andExpect(status().isUnauthorized());
        // doğru imza ama bayat zaman damgası (tekrar oynatma koruması)
        String oldTimestamp = String.valueOf(Instant.now().minusSeconds(3600).getEpochSecond());
        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(good.body())
                .header("X-Sandbox-Timestamp", oldTimestamp).header("X-Sandbox-Signature", sandbox.sign(oldTimestamp, good.body())))
            .andExpect(status().isUnauthorized());

        assertThat(events(eventId)).isZero();
        assertThat(paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(orderStatus(o.id())).isEqualTo("PENDING_PAYMENT");
        // Geçerli teslimat hâlâ çalışır:
        hook(good).andExpect(status().isOk());
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
    }

    @Test
    void aSignedButMalformedBodyAndAnUnknownProviderAreRefused() throws Exception {
        String body = "{\"eventId\":\"x\"}";
        String ts = String.valueOf(Instant.now().getEpochSecond());
        mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Sandbox-Timestamp", ts).header("X-Sandbox-Signature", sandbox.sign(ts, body)))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_WEBHOOK"));
        mvc.perform(post("/api/v1/payments/webhooks/yok").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNotFound());
    }

    @Test
    void anEventForAnUnknownPaymentIsAcknowledgedAndRecorded() throws Exception {
        String eventId = evt();
        hook(sandbox.delivery(eventId, EventType.SUCCEEDED, UUID.randomUUID(), "sbx_baska", 1000, "TRY"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(jdbc.queryForObject("select outcome from payment_events where provider_event_id = ?", String.class, eventId))
            .isEqualTo("UNKNOWN_PAYMENT");
    }

    @Test
    void anAmountMismatchIsNeverAppliedAndIsFlaggedForReview() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());

        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total() - 1)).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(orderStatus(o.id())).isEqualTo("PENDING_PAYMENT");
        assertThat(review(paymentId)).isEqualTo("AMOUNT_MISMATCH");

        hook(sandbox.delivery(evt(), EventType.SUCCEEDED, paymentId, sandbox.referenceOf(paymentId).orElseThrow(), o.total(), "USD"))
            .andExpect(status().isOk());
        assertThat(orderStatus(o.id())).isEqualTo("PENDING_PAYMENT");
    }

    // ---------- çelişkili ve geç gelen sonuçlar
    @Test
    void aLateSuccessAfterAFailureIsAppliedAndFlagged() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        hook(event(evt(), EventType.FAILED, paymentId, o.total())).andExpect(status().isOk());
        assertThat(paymentStatus(paymentId)).isEqualTo("FAILED");

        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("APPLIED"));
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(review(paymentId)).isEqualTo("LATE_SUCCESS");
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED"); // rezervasyon hâlâ geçerliydi
    }

    @Test
    void aLateSuccessAfterTheOrderWasCancelledIsFlaggedForARefund() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        hook(event(evt(), EventType.FAILED, paymentId, o.total())).andExpect(status().isOk());

        jdbc.update("update orders set reservation_expires_at = now() - interval '1 minute' where id = ?", o.id());
        jdbc.update("update stock_reservations set expires_at = now() - interval '1 minute' where reference_id = ?", o.id());
        orderService.autoCancelDue();
        assertThat(orderStatus(o.id())).isEqualTo("CANCELLED");

        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(status().isOk());
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(review(paymentId)).isEqualTo("PAID_CANCELLED_ORDER");
        assertThat(orderStatus(o.id())).isEqualTo("CANCELLED"); // iade 4b'de
    }

    @Test
    void aFailureAfterASuccessDoesNotUndoThePaymentButIsFlagged() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        hook(event(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(status().isOk());

        hook(event(evt(), EventType.FAILED, paymentId, o.total())).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(review(paymentId)).isEqualTo("CONFLICTING_FAILURE");
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
    }

    // ---------- kurallar
    @Test
    void anOrderCannotBePaidTwiceOutsideItsWindowOrAfterCancellation() throws Exception {
        Order paid = placeOrder(10000, 1);
        pay(paid, key()).andExpect(status().isCreated());
        hook(event(evt(), EventType.SUCCEEDED, paymentOf(paid.id()), paid.total())).andExpect(status().isOk());
        pay(paid, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_PAID"));

        Order late = placeOrder(10000, 1);
        jdbc.update("update orders set reservation_expires_at = now() - interval '1 minute' where id = ?", late.id());
        pay(late, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_WINDOW_CLOSED"));
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id = ?", Integer.class, late.id())).isZero();

        Order cancelled = placeOrder(10000, 1);
        mvc.perform(post("/api/v1/orders/cancel").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(ref(cancelled)))
            .andExpect(status().isOk());
        pay(cancelled, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_NOT_PAYABLE"));
    }

    @Test
    void thePaymentAttemptsAreLimited() throws Exception {
        Order o = placeOrder(10000, 1);
        for (int i = 0; i < 5; i++) {
            sandbox.behaveNext(Behavior.REJECT);
            pay(o, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("FAILED"));
        }
        pay(o, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
    }

    @Test
    void theIdempotencyKeyIsRequiredAndValidated() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        pay(o, "kisa").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"));
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id = ?", Integer.class, o.id())).isZero();
    }

    @Test
    void guestsNeedTheRightNumberAndTokenAndWritesNeedCsrf() throws Exception {
        Order a = placeOrder(10000, 1);
        Order b = placeOrder(10000, 1);
        mvc.perform(post("/api/v1/orders/payments").with(csrf()).header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + a.number() + "\",\"token\":\"" + b.token() + "\"}")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/orders/payments").with(csrf()).header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + a.number() + "\",\"token\":\"" + "x".repeat(43) + "\"}")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/orders/payments").header("Idempotency-Key", key()).contentType(MediaType.APPLICATION_JSON).content(ref(a)))
            .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id in (?, ?)", Integer.class, a.id(), b.id())).isZero();
    }

    @Test
    void aPaymentInProgressBlocksCancellationAutoCancellationAndReservationExpiry() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());

        mvc.perform(post("/api/v1/orders/cancel").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(ref(o)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PAYMENT_IN_PROGRESS"));

        jdbc.update("update orders set reservation_expires_at = now() - interval '1 minute' where id = ?", o.id());
        jdbc.update("update stock_reservations set expires_at = now() - interval '1 minute' where reference_id = ?", o.id());
        orderService.autoCancelDue();
        reservations.expireDue();

        assertThat(orderStatus(o.id())).isEqualTo("PENDING_PAYMENT");
        assertThat(reservationStatus(o.id())).isEqualTo("ACTIVE"); // bekleme işareti rezervasyonu korur
    }

    @Test
    void concurrentInitiationsWithDifferentKeysCreateExactlyOnePayment() throws Exception {
        Order o = placeOrder(10000, 1);
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    payments.initiate(new PaymentService.Payer(null, o.number(), o.token()), key());
                    return true;
                } catch (ApiException e) {
                    assertThat(e.code()).isEqualTo("PAYMENT_IN_PROGRESS");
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
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id = ?", Integer.class, o.id())).isEqualTo(1);
        assertThat(sandbox.paymentCount()).isEqualTo(1);
    }

    // ---------- müşteri akışı
    @Test
    void aCustomerPaysOnlyHerOwnOrderThroughHerSession() throws Exception {
        CustomerOrder mine = customerOrder();
        CustomerOrder stranger = customerOrder();
        String url = "/api/v1/me/orders/" + mine.number() + "/payments";

        mvc.perform(post(url).with(csrf()).cookie(stranger.session()).header("Idempotency-Key", key())).andExpect(status().isNotFound());
        mvc.perform(get(url).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(post(url).with(csrf()).header("Idempotency-Key", key())).andExpect(status().isUnauthorized());

        mvc.perform(post(url).with(csrf()).cookie(mine.session()).header("Idempotency-Key", key())).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.amountMinor").value(mine.total()));
        mvc.perform(get(url).cookie(mine.session())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].status").value("PENDING"));

        UUID paymentId = paymentOf(mine.id());
        hook(event(evt(), EventType.SUCCEEDED, paymentId, mine.total())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/orders/" + mine.number()).cookie(mine.session())).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id = ?", Integer.class, stranger.id())).isZero();
    }
}
