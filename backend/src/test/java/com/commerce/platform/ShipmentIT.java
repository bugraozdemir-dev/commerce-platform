package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.fulfillment.shipments.domain.ShippingProvider.EventType;
import com.commerce.platform.fulfillment.shipments.infrastructure.SandboxShippingProvider;
import com.commerce.platform.fulfillment.shipments.infrastructure.SandboxShippingProvider.Behavior;
import com.commerce.platform.fulfillment.shipments.infrastructure.SandboxShippingProvider.Delivery;
import com.commerce.platform.inventory.StockReservations;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.RefundBehavior;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class ShipmentIT extends PaymentFlowSupport {

    private static final String HOOK = "/api/v1/shipping/webhooks/sandbox";
    private record CustomerOrder(jakarta.servlet.http.Cookie session, String number, UUID id, long total) {}
    @Autowired SandboxShippingProvider cargo;
    @Autowired StockReservations reservations;
    AdminPrincipal owner;

    @BeforeEach
    void setUp() {
        owner = admin(AdminRole.OWNER);
        cargo.reset();
    }

    private ResultActions ship(AdminPrincipal who, Order o, UUID item, int qty, String idempotencyKey) throws Exception {
        return mvc.perform(post("/api/v1/admin/orders/" + o.number() + "/shipments").with(user(who)).with(csrf()).header("Idempotency-Key", idempotencyKey)
            .contentType(MediaType.APPLICATION_JSON).content("{\"lines\":[{\"orderItemId\":\"" + item + "\",\"quantity\":" + qty + "}]}"));
    }

    private UUID shipmentIdFrom(ResultActions r) throws Exception {
        return UUID.fromString(body(r.andReturn()).get("id").asText());
    }

    private String shipmentStatus(UUID id) {
        return jdbc.queryForObject("select status from shipments where id = ?", String.class, id);
    }

    private String trackingOf(UUID id) {
        return jdbc.queryForObject("select tracking_number from shipments where id = ?", String.class, id);
    }

    private ResultActions hook(Delivery d) throws Exception {
        return mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(d.body())
            .header("X-Sandbox-Timestamp", d.timestamp()).header("X-Sandbox-Signature", d.signature()));
    }

    private ResultActions event(UUID shipmentId, EventType type) throws Exception {
        return hook(cargo.delivery(evt(), type, shipmentId, trackingOf(shipmentId)));
    }

    private int shippedMovements(UUID orderId) {
        return jdbc.queryForObject("select count(*) from stock_movements where reason = 'SHIPPED' and inventory_item_id in "
            + "(select id from inventory_items where variant_id = (select variant_id from order_items where order_id = ? limit 1))", Integer.class, orderId);
    }

    @Test
    void aCreatedShipmentPreparesTheOrderButKeepsTheStockReservedAndBlocksCancelAndRefund() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());
        UUID shipment = shipmentIdFrom(ship(owner, o, item, 3, key()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("CREATED")).andExpect(jsonPath("$.trackingNumber").isNotEmpty())
            .andExpect(jsonPath("$.labelUrl").isNotEmpty()).andExpect(jsonPath("$.carrierCode").value("ARAS")));

        assertThat(orderStatus(o.id())).isEqualTo("PROCESSING");
        assertThat(reserved(o.id())).isEqualTo(3);
        assertThat(onHand(o.id())).isEqualTo(50);
        cancelAndRefund(owner, o.number(), key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_NOT_CANCELLABLE"));

        mvc.perform(get("/api/v1/admin/orders/" + o.number() + "/shipments").with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(shipment.toString()))
            .andExpect(jsonPath("$[0].items[0].quantity").value(3));
    }

    @Test
    void handingOverConsumesTheStockAndDeliveryCompletesTheOrder() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID shipment = shipmentIdFrom(ship(owner, o, orderItemId(o.id()), 3, key()).andExpect(status().isCreated()));

        event(shipment, EventType.PICKED_UP).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("APPLIED"));
        assertThat(shipmentStatus(shipment)).isEqualTo("IN_TRANSIT");
        assertThat(orderStatus(o.id())).isEqualTo("FULFILLED");
        assertThat(onHand(o.id())).isEqualTo(47);
        assertThat(reserved(o.id())).isZero();
        assertThat(shippedMovements(o.id())).isEqualTo(1);
        assertThat(emailsTo("misafir@example.com", "kargoya verildi")).isEqualTo(1);

        event(shipment, EventType.DELIVERED).andExpect(jsonPath("$.result").value("APPLIED"));
        assertThat(shipmentStatus(shipment)).isEqualTo("DELIVERED");
        assertThat(orderStatus(o.id())).isEqualTo("COMPLETED");
        assertThat(emailsTo("misafir@example.com", "teslim edildi")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select string_agg(to_status, ',' order by created_at) from order_status_history where order_id = ?", String.class, o.id()))
            .isEqualTo("PENDING_PAYMENT,CONFIRMED,PROCESSING,FULFILLED,COMPLETED");
    }

    @Test
    void partialShipmentsMoveTheOrderThroughPartiallyFulfilledToFulfilled() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());
        UUID first = shipmentIdFrom(ship(owner, o, item, 2, key()).andExpect(status().isCreated()));
        event(first, EventType.PICKED_UP).andExpect(status().isOk());
        assertThat(orderStatus(o.id())).isEqualTo("PARTIALLY_FULFILLED");
        assertThat(onHand(o.id())).isEqualTo(48);
        assertThat(reserved(o.id())).isEqualTo(1);

        ship(owner, o, item, 2, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIPMENT_QUANTITY_EXCEEDED"));
        UUID second = shipmentIdFrom(ship(owner, o, item, 1, key()).andExpect(status().isCreated()));
        event(second, EventType.PICKED_UP).andExpect(status().isOk());
        assertThat(orderStatus(o.id())).isEqualTo("FULFILLED");
        assertThat(onHand(o.id())).isEqualTo(47);
        assertThat(reserved(o.id())).isZero();

        event(first, EventType.DELIVERED).andExpect(status().isOk());
        assertThat(orderStatus(o.id())).isEqualTo("FULFILLED"); // ikinci gönderi henüz teslim edilmedi
        event(second, EventType.DELIVERED).andExpect(status().isOk());
        assertThat(orderStatus(o.id())).isEqualTo("COMPLETED");
    }

    @Test
    void refundedItemsAreNotShippedAndTheLeftoverReservationIsReleased() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, o.number(), itemsBody(item, 1, false), key()).andExpect(status().isCreated());

        ship(owner, o, item, 3, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIPMENT_QUANTITY_EXCEEDED"));
        UUID shipment = shipmentIdFrom(ship(owner, o, item, 2, key()).andExpect(status().isCreated()));
        event(shipment, EventType.PICKED_UP).andExpect(status().isOk());

        assertThat(orderStatus(o.id())).isEqualTo("FULFILLED");
        assertThat(onHand(o.id())).isEqualTo(48);
        assertThat(reserved(o.id())).isZero(); // iade edilen 1 adedin rezervasyonu serbest kaldı
    }

    @Test
    void cancellingTheOnlyPreparedShipmentReopensCancelAndRefundButShippedOnesCannotBeCancelled() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());
        UUID shipment = shipmentIdFrom(ship(owner, o, item, 3, key()).andExpect(status().isCreated()));

        mvc.perform(post("/api/v1/admin/shipments/" + shipment + "/cancel").with(user(owner)).with(csrf())).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(cargo.wasCancelled(shipment)).isTrue();
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        mvc.perform(post("/api/v1/admin/shipments/" + shipment + "/cancel").with(user(owner)).with(csrf())).andExpect(status().isOk()); // idempotent
        event(shipment, EventType.PICKED_UP).andExpect(jsonPath("$.result").value("IGNORED")); // iptal edilene gelen olay uygulanmaz
        assertThat(onHand(o.id())).isEqualTo(50);

        UUID second = shipmentIdFrom(ship(owner, o, item, 3, key()).andExpect(status().isCreated())); // iptal edilen adet yeniden gönderilebilir
        event(second, EventType.PICKED_UP).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/shipments/" + second + "/cancel").with(user(owner)).with(csrf())).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SHIPMENT_NOT_CANCELLABLE"));

        Order other = paidOrder(10000, 1);
        UUID prepared = shipmentIdFrom(ship(owner, other, orderItemId(other.id()), 1, key()).andExpect(status().isCreated()));
        mvc.perform(post("/api/v1/admin/shipments/" + prepared + "/cancel").with(user(owner)).with(csrf())).andExpect(status().isOk());
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        cancelAndRefund(owner, other.number(), key()).andExpect(status().isCreated());
        assertThat(orderStatus(other.id())).isEqualTo("CANCELLED");
    }

    @Test
    void aProviderRejectionCancelsTheShipmentRestoresTheOrderAndAllowsARetry() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID item = orderItemId(o.id());
        cargo.behaveNext(Behavior.REJECT);
        ship(owner, o, item, 1, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("CANCELLED"))
            .andExpect(jsonPath("$.failureCode").value("ADDRESS_NOT_SERVICEABLE"));
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        ship(owner, o, item, 1, key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    void aTimeoutAfterTheCarrierCreatedTheShipmentResumesWithoutASecondOne() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID item = orderItemId(o.id());
        String key = key();
        cargo.behaveNext(Behavior.TIMEOUT_AFTER);

        UUID id = shipmentIdFrom(ship(owner, o, item, 2, key).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("REQUESTED")));
        ship(owner, o, item, 1, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIPMENT_IN_PROGRESS"));
        ship(owner, o, item, 2, key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CREATED")).andExpect(jsonPath("$.id").value(id.toString()));
        assertThat(cargo.shipmentCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from shipments where order_id = ?", Integer.class, o.id())).isEqualTo(1);
    }

    @Test
    void theSameKeyReturnsTheSameShipment() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID item = orderItemId(o.id());
        String key = key();
        ship(owner, o, item, 2, key).andExpect(status().isCreated());
        ship(owner, o, item, 2, key).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from shipments where order_id = ?", Integer.class, o.id())).isEqualTo(1);
    }

    @Test
    void aDeliveredEventAloneImpliesTheHandOver() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID shipment = shipmentIdFrom(ship(owner, o, orderItemId(o.id()), 1, key()).andExpect(status().isCreated()));
        event(shipment, EventType.DELIVERED).andExpect(jsonPath("$.result").value("APPLIED"));
        assertThat(shipmentStatus(shipment)).isEqualTo("DELIVERED");
        assertThat(orderStatus(o.id())).isEqualTo("COMPLETED");
        assertThat(onHand(o.id())).isEqualTo(49);
    }

    @Test
    void webhookSignaturesDuplicatesAndUnknownShipmentsAreHandled() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID shipment = shipmentIdFrom(ship(owner, o, orderItemId(o.id()), 1, key()).andExpect(status().isCreated()));
        String eventId = evt();
        Delivery good = cargo.delivery(eventId, EventType.PICKED_UP, shipment, trackingOf(shipment));

        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(good.body().replace("PICKED_UP", "DELIVERED"))
            .header("X-Sandbox-Timestamp", good.timestamp()).header("X-Sandbox-Signature", good.signature())).andExpect(status().isUnauthorized());
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(good.body())).andExpect(status().isUnauthorized());
        String old = String.valueOf(Instant.now().minusSeconds(3600).getEpochSecond());
        mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content(good.body())
            .header("X-Sandbox-Timestamp", old).header("X-Sandbox-Signature", cargo.sign(old, good.body()))).andExpect(status().isUnauthorized());
        assertThat(shipmentStatus(shipment)).isEqualTo("CREATED");

        hook(good).andExpect(jsonPath("$.result").value("APPLIED"));
        hook(good).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("DUPLICATE"));
        event(shipment, EventType.PICKED_UP).andExpect(jsonPath("$.result").value("IGNORED")); // yeni olay kimliği, zaten uygulanmış
        assertThat(onHand(o.id())).isEqualTo(49);
        assertThat(shippedMovements(o.id())).isEqualTo(1);

        hook(cargo.delivery(evt(), EventType.PICKED_UP, UUID.randomUUID(), "SBX0000000000")).andExpect(jsonPath("$.result").value("IGNORED"));
        mvc.perform(post("/api/v1/shipping/webhooks/yok").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isNotFound());
    }

    @Test
    void rulesRolesAndCsrfAreEnforced() throws Exception {
        Order unpaid = placeOrder(10000, 1);
        ship(owner, unpaid, orderItemId(unpaid.id()), 1, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_NOT_SHIPPABLE"));

        Order o = paidOrder(10000, 2);
        UUID item = orderItemId(o.id());
        ship(owner, o, UUID.randomUUID(), 1, key()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SHIPMENT_LINE_UNKNOWN"));
        ship(owner, o, item, 3, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIPMENT_QUANTITY_EXCEEDED"));
        ship(owner, o, item, 1, "kisa").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"));
        mvc.perform(post("/api/v1/admin/orders/" + o.number() + "/shipments").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"lines\":[]}")).andExpect(status().isBadRequest());
        ship(admin(AdminRole.SUPPORT), o, item, 1, key()).andExpect(status().isForbidden());
        ship(admin(AdminRole.CATALOG_MANAGER), o, item, 1, key()).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/orders/" + o.number() + "/shipments").with(user(owner)).header("Idempotency-Key", key())
            .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden()); // CSRF yok
        assertThat(jdbc.queryForObject("select count(*) from shipments where order_id in (?, ?)", Integer.class, o.id(), unpaid.id())).isZero();
        ship(admin(AdminRole.ORDER_MANAGER), o, item, 1, key()).andExpect(status().isCreated());
    }

    @Test
    void theSandboxToolsDriveTheSameWebhookPathAndAreOwnerOnly() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID shipment = shipmentIdFrom(ship(owner, o, orderItemId(o.id()), 1, key()).andExpect(status().isCreated()));
        String base = "/api/v1/admin/sandbox/shipping";

        mvc.perform(post(base + "/shipments/" + shipment + "/events").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"PICKED_UP\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("APPLIED"));
        assertThat(orderStatus(o.id())).isEqualTo("FULFILLED");
        mvc.perform(post(base + "/shipments/" + UUID.randomUUID() + "/events").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"type\":\"DELIVERED\"}")).andExpect(status().isNotFound());
        mvc.perform(get(base + "/overview").with(user(admin(AdminRole.ORDER_MANAGER)))).andExpect(status().isForbidden());
        MvcResult r = mvc.perform(get(base + "/overview").with(user(owner))).andExpect(status().isOk()).andReturn();
        assertThat(r.getResponse().getContentAsString()).contains("NORMAL");
    }

    @Test
    void releasingAfterAPartialShipmentOnlyFreesWhatIsStillReserved() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID shipment = shipmentIdFrom(ship(owner, o, orderItemId(o.id()), 2, key()).andExpect(status().isCreated()));
        event(shipment, EventType.PICKED_UP).andExpect(status().isOk());
        assertThat(onHand(o.id())).isEqualTo(48);
        assertThat(reserved(o.id())).isEqualTo(1);

        reservations.release(o.id()); // kalan 1 adet serbest kalır; tüketilen 2 tekrar düşülmez
        assertThat(reserved(o.id())).isZero();
        assertThat(onHand(o.id())).isEqualTo(48);
        reservations.release(o.id()); // idempotent
        assertThat(reserved(o.id())).isZero();
    }

    @Test
    void theShippableViewComputesQuantitiesOnTheServerAndStaysConsistentWithCreation() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());
        String url = "/api/v1/admin/orders/" + o.number() + "/shippable";

        mvc.perform(get(url).with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.canCreate").value(true)).andExpect(jsonPath("$.blockedReason").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.items[0].orderItemId").value(item.toString())).andExpect(jsonPath("$.items[0].sku").isNotEmpty())
            .andExpect(jsonPath("$.items[0].ordered").value(3)).andExpect(jsonPath("$.items[0].shippable").value(3));

        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, o.number(), itemsBody(item, 1, false), key()).andExpect(status().isCreated());
        UUID shipment = shipmentIdFrom(ship(owner, o, item, 1, key()).andExpect(status().isCreated()));
        mvc.perform(get(url).with(user(owner)))
            .andExpect(jsonPath("$.items[0].refunded").value(1)).andExpect(jsonPath("$.items[0].inShipments").value(1))
            .andExpect(jsonPath("$.items[0].shippable").value(1));

        mvc.perform(post("/api/v1/admin/shipments/" + shipment + "/cancel").with(user(owner)).with(csrf())).andExpect(status().isOk());
        mvc.perform(get(url).with(user(owner))).andExpect(jsonPath("$.items[0].inShipments").value(0)).andExpect(jsonPath("$.items[0].shippable").value(2));

        ship(owner, o, item, 3, key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SHIPMENT_QUANTITY_EXCEEDED"));
        ship(owner, o, item, 2, key()).andExpect(status().isCreated());
        mvc.perform(get(url).with(user(owner))).andExpect(jsonPath("$.canCreate").value(false))
            .andExpect(jsonPath("$.blockedReason").value("NOTHING_TO_SHIP")).andExpect(jsonPath("$.items[0].shippable").value(0));
    }

    @Test
    void theShippableViewReportsWhyCreationIsBlockedAndIsRoleProtected() throws Exception {
        Order unpaid = placeOrder(10000, 1);
        mvc.perform(get("/api/v1/admin/orders/" + unpaid.number() + "/shippable").with(user(owner)))
            .andExpect(jsonPath("$.canCreate").value(false)).andExpect(jsonPath("$.blockedReason").value("ORDER_NOT_SHIPPABLE"));

        Order o = paidOrder(10000, 2);
        cargo.behaveNext(Behavior.TIMEOUT_AFTER);
        ship(owner, o, orderItemId(o.id()), 1, key()).andExpect(status().isAccepted());
        mvc.perform(get("/api/v1/admin/orders/" + o.number() + "/shippable").with(user(owner)))
            .andExpect(jsonPath("$.canCreate").value(false)).andExpect(jsonPath("$.blockedReason").value("SHIPMENT_IN_PROGRESS"));

        mvc.perform(get("/api/v1/admin/orders/" + o.number() + "/shippable").with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/orders/" + o.number() + "/shippable")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/orders/SP-2026-9999999/shippable").with(user(owner))).andExpect(status().isNotFound());
    }

    private CustomerOrder customerPaidOrder() throws Exception {
        String email = "trk-" + UUID.randomUUID() + "@example.com";
        MvcResult reg = mvc.perform(post("/api/v1/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"%s","password":"uzun-bir-parola-123","firstName":"Ayşe","lastName":"Yılmaz",
             "termsAccepted":true,"termsVersion":"draft-1","marketingConsent":false}""".formatted(email))).andExpect(status().isCreated()).andReturn();
        var session = reg.getResponse().getCookie("CUSTOMER_SESSION");
        String addressId = body(mvc.perform(post("/api/v1/me/addresses").with(csrf()).cookie(session).contentType(MediaType.APPLICATION_JSON).content("""
            {"label":"Ev","recipientName":"Ayşe Yılmaz","phone":"0532 123 45 67","province":"İstanbul","district":"Kadıköy",
             "addressLine":"Moda Cad. No:1 D:2","postalCode":"34710","makeDefault":false}""")).andExpect(status().isCreated()).andReturn()).get("id").asText();
        mvc.perform(post("/api/v1/cart/items").with(csrf()).cookie(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"variantId\":\"" + variant(50, 10000) + "\",\"quantity\":1}")).andExpect(status().isOk());
        String sessionId = body(mvc.perform(post(SESSIONS).with(csrf()).cookie(session).contentType(MediaType.APPLICATION_JSON)
            .content("{\"savedAddressId\":\"" + addressId + "\"" + CONSENT + "}")).andExpect(status().isCreated()).andReturn()).get("id").asText();
        var order = body(mvc.perform(post(SESSIONS + "/" + sessionId + "/confirm").with(csrf()).cookie(session))
            .andExpect(status().isCreated()).andReturn()).get("order");
        UUID id = UUID.fromString(order.get("id").asText());
        String number = order.get("orderNumber").asText();
        long total = order.get("totals").get("totalMinor").asLong();
        mvc.perform(post("/api/v1/me/orders/" + number + "/payments").with(csrf()).cookie(session).header("Idempotency-Key", key())).andExpect(status().isCreated());
        hook(paymentEvent(evt(), com.commerce.platform.payments.domain.PaymentProvider.EventType.SUCCEEDED, paymentOf(id), total)).andExpect(status().isOk());
        return new CustomerOrder(session, number, id, total);
    }

    private ResultActions guestShipments(Order o, String token) throws Exception {
        return mvc.perform(post("/api/v1/orders/shipments").with(csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + o.number() + "\",\"token\":\"" + token + "\"}"));
    }

    @Test
    void guestsSeeOnlyPublicShipmentDataAndTheTrackingNumberAppearsOnlyAfterHandOver() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID shipment = shipmentIdFrom(ship(owner, o, orderItemId(o.id()), 2, key()).andExpect(status().isCreated()));

        guestShipments(o, o.token()).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].status").value("CREATED")).andExpect(jsonPath("$[0].carrierCode").value("ARAS"))
            .andExpect(jsonPath("$[0].trackingNumber").doesNotExist()).andExpect(jsonPath("$[0].labelUrl").doesNotExist())
            .andExpect(jsonPath("$[0].failureCode").doesNotExist()).andExpect(jsonPath("$[0].items[0].quantity").value(2))
            .andExpect(jsonPath("$[0].items[0].productName").isNotEmpty());

        event(shipment, EventType.PICKED_UP).andExpect(status().isOk());
        guestShipments(o, o.token()).andExpect(jsonPath("$[0].status").value("IN_TRANSIT"))
            .andExpect(jsonPath("$[0].trackingNumber").value(trackingOf(shipment))).andExpect(jsonPath("$[0].shippedAt").exists());
        event(shipment, EventType.DELIVERED).andExpect(status().isOk());
        guestShipments(o, o.token()).andExpect(jsonPath("$[0].status").value("DELIVERED")).andExpect(jsonPath("$[0].deliveredAt").exists());
    }

    @Test
    void internalShipmentStatesAndOtherOrdersAreNeverExposed() throws Exception {
        Order cancelled = paidOrder(10000, 1);
        UUID sh = shipmentIdFrom(ship(owner, cancelled, orderItemId(cancelled.id()), 1, key()).andExpect(status().isCreated()));
        mvc.perform(post("/api/v1/admin/shipments/" + sh + "/cancel").with(user(owner)).with(csrf())).andExpect(status().isOk());
        guestShipments(cancelled, cancelled.token()).andExpect(jsonPath("$.length()").value(0));

        Order uncertain = paidOrder(10000, 1);
        cargo.behaveNext(Behavior.TIMEOUT_AFTER);
        ship(owner, uncertain, orderItemId(uncertain.id()), 1, key()).andExpect(status().isAccepted());
        guestShipments(uncertain, uncertain.token()).andExpect(jsonPath("$.length()").value(0)); // REQUESTED gösterilmez

        guestShipments(uncertain, cancelled.token()).andExpect(status().isNotFound());   // başka siparişin anahtarı
        guestShipments(uncertain, "x".repeat(43)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/orders/shipments").contentType(MediaType.APPLICATION_JSON)
            .content("{\"orderNumber\":\"" + uncertain.number() + "\",\"token\":\"" + uncertain.token() + "\"}")).andExpect(status().isForbidden()); // CSRF yok
    }

    @Test
    void customersSeeOnlyTheirOwnShipments() throws Exception {
        CustomerOrder mine = customerPaidOrder();
        CustomerOrder stranger = customerPaidOrder();
        UUID item = orderItemId(mine.id());
        ship(owner, new Order(mine.number(), null, mine.id(), mine.total()), item, 1, key()).andExpect(status().isCreated());

        mvc.perform(get("/api/v1/me/orders/" + mine.number() + "/shipments").cookie(mine.session())).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].status").value("CREATED"));
        mvc.perform(get("/api/v1/me/orders/" + mine.number() + "/shipments").cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/me/orders/" + mine.number() + "/shipments")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/orders/SP-2026-9999999/shipments").cookie(mine.session())).andExpect(status().isNotFound());
    }

}
