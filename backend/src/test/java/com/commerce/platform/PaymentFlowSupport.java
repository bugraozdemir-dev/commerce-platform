package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.catalog.domain.*;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.notifications.infrastructure.OutboxWorker;
import com.commerce.platform.payments.domain.PaymentProvider.EventType;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.Delivery;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** İade ve uzlaştırma testlerinin ortak kurulumu: sipariş oluştur, öde, webhook gönder, admin çağrıları. */
abstract class PaymentFlowSupport {

    static final String SESSIONS = "/api/v1/checkout/sessions";
    static final String WEBHOOK = "/api/v1/payments/webhooks/sandbox";
    static final String CONSENT = ",\"distanceSalesAccepted\":true,\"distanceSalesVersion\":\"draft-1\"";
    static final String ADDRESS = """
        {"recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
         "neighborhood":"Caferağa","addressLine":"Moda Cad. No:1 D:2","postalCode":"34710"}""";

    record Order(String number, String token, UUID id, long total) {}

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;
    @Autowired WarehouseRepository warehouses;
    @Autowired AdminUserRepository adminUsers;
    @Autowired PasswordEncoder encoder;
    @Autowired OutboxWorker worker;
    @Autowired CapturingMailConfig.CapturingMailSender mail;
    @Autowired SandboxPaymentProvider sandbox;

    UUID warehouseId;

    @BeforeEach
    void resetFixtures() {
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
        warehouseId = warehouses.save(new Warehouse("Z" + s, "Depo " + s, "İstanbul", null)).getId();
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 50) {
            // önceki testlerden kalan bekleyen e-postaları boşalt
        }
        mail.sent.clear();
        sandbox.reset();
    }

    // ---------- sipariş kurulumu
    UUID variant(int onHand, long priceMinor) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Product p = new Product("İade Ürünü " + s, "iade-" + s, null, null);
        p.update(p.getName(), p.getSlug(), null, null, ProductStatus.ACTIVE);
        p = products.save(p);
        UUID id = variants.save(new ProductVariant(p.getId(), "RF-" + s, "Varyant " + s, Map.of(), priceMinor, null,
            new BigDecimal("20"), null, null)).getId();
        jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
            UUID.randomUUID(), id, warehouseId, onHand);
        return id;
    }

    JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString());
    }

    Order placeOrder(long priceMinor, int qty) throws Exception {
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

    /** Sipariş + başarılı ödeme: sipariş CONFIRMED, rezervasyon COMMITTED. */
    Order paidOrder(long priceMinor, int qty) throws Exception {
        Order o = placeOrder(priceMinor, qty);
        pay(o, key()).andExpect(status().isCreated());
        hook(paymentEvent(evt(), EventType.SUCCEEDED, paymentOf(o.id()), o.total())).andExpect(status().isOk());
        return o;
    }

    UUID orderItemId(UUID orderId) {
        return jdbc.queryForObject("select id from order_items where order_id = ? order by line_no limit 1", UUID.class, orderId);
    }

    // ---------- istek yardımcıları
    static String key() {
        return UUID.randomUUID().toString();
    }

    static String evt() {
        return "evt-" + UUID.randomUUID();
    }

    ResultActions pay(Order o, String idempotencyKey) throws Exception {
        return mvc.perform(post("/api/v1/orders/payments").with(csrf()).header("Idempotency-Key", idempotencyKey)
            .contentType(MediaType.APPLICATION_JSON).content("{\"orderNumber\":\"" + o.number() + "\",\"token\":\"" + o.token() + "\"}"));
    }

    ResultActions hook(Delivery d) throws Exception {
        // CSRF belirteci YOK: webhook sağlayıcının sunucusundan gelir, kimlik doğrulama imzadır.
        return mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON).content(d.body())
            .header("X-Sandbox-Timestamp", d.timestamp()).header("X-Sandbox-Signature", d.signature()));
    }

    Delivery paymentEvent(String eventId, EventType type, UUID paymentId, long amountMinor) {
        return sandbox.delivery(eventId, type, paymentId, sandbox.referenceOf(paymentId).orElse("sbx_bilinmiyor"), amountMinor, "TRY");
    }

    Delivery refundEvent(String eventId, EventType type, UUID paymentId, UUID refundId, long amountMinor) {
        return sandbox.refundDelivery(eventId, type, paymentId, refundId, sandbox.refundReferenceOf(refundId).orElse("sbr_bilinmiyor"), amountMinor, "TRY");
    }

    AdminPrincipal admin(AdminRole role) {
        return AdminPrincipal.from(adminUsers.save(new AdminUser("rf-" + UUID.randomUUID() + "@example.com",
            encoder.encode("not-used-password-1"), role)));
    }

    ResultActions refundItems(AdminPrincipal who, String number, String requestBody, String idempotencyKey) throws Exception {
        var request = post("/api/v1/admin/orders/" + number + "/refunds").with(user(who)).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(requestBody);
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mvc.perform(request);
    }

    static String itemsBody(UUID orderItemId, int quantity, boolean includeShipping) {
        return "{\"lines\":[{\"orderItemId\":\"" + orderItemId + "\",\"quantity\":" + quantity + "}],\"includeShipping\":" + includeShipping
            + ",\"reason\":\"CUSTOMER_REQUEST\",\"note\":\"test\"}";
    }

    static String shippingOnlyBody() {
        return "{\"lines\":[],\"includeShipping\":true,\"reason\":\"PRICE_ADJUSTMENT\",\"note\":null}";
    }

    ResultActions cancelAndRefund(AdminPrincipal who, String number, String idempotencyKey) throws Exception {
        return mvc.perform(post("/api/v1/admin/orders/" + number + "/cancel-and-refund").with(user(who)).with(csrf())
            .header("Idempotency-Key", idempotencyKey).contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"müşteri vazgeçti\"}"));
    }

    // ---------- veritabanı yardımcıları
    UUID paymentOf(UUID orderId) {
        return jdbc.queryForObject("select id from payments where order_id = ? order by created_at desc limit 1", UUID.class, orderId);
    }

    String paymentStatus(UUID paymentId) {
        return jdbc.queryForObject("select status from payments where id = ?", String.class, paymentId);
    }

    long refundedMinor(UUID paymentId) {
        return jdbc.queryForObject("select refunded_minor from payments where id = ?", Long.class, paymentId);
    }

    long refundPendingMinor(UUID paymentId) {
        return jdbc.queryForObject("select refund_pending_minor from payments where id = ?", Long.class, paymentId);
    }

    String orderStatus(UUID orderId) {
        return jdbc.queryForObject("select status from orders where id = ?", String.class, orderId);
    }

    String refundStatus(UUID refundId) {
        return jdbc.queryForObject("select status from refunds where id = ?", String.class, refundId);
    }

    int onHand(UUID orderId) {
        return jdbc.queryForObject("select i.on_hand from inventory_items i where i.variant_id = "
            + "(select variant_id from order_items where order_id = ? limit 1) and i.warehouse_id = ?", Integer.class, orderId, warehouseId);
    }

    int reserved(UUID orderId) {
        return jdbc.queryForObject("select i.reserved from inventory_items i where i.variant_id = "
            + "(select variant_id from order_items where order_id = ? limit 1) and i.warehouse_id = ?", Integer.class, orderId, warehouseId);
    }

    int returnedMovements(UUID orderId) {
        return jdbc.queryForObject("""
            select count(*) from stock_movements m join inventory_items i on i.id = m.inventory_item_id
             where m.reason = 'RETURNED' and i.variant_id = (select variant_id from order_items where order_id = ? limit 1)""", Integer.class, orderId);
    }

    int emailsTo(String recipient, String subjectPart) {
        int guard = 0;
        while (worker.processBatch() > 0 && guard++ < 20) {
            // kuyruk boşalana kadar
        }
        return (int) mail.sent.stream().filter(m -> recipient.equals(m.getTo()[0]) && m.getSubject().contains(subjectPart)).count();
    }
}
