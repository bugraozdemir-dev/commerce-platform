package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.payments.application.RefundCalculator;
import com.commerce.platform.payments.application.RefundService;
import com.commerce.platform.payments.domain.PaymentProvider.EventType;
import com.commerce.platform.payments.domain.RefundReason;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.RefundBehavior;
import com.commerce.platform.shared.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class RefundIT extends PaymentFlowSupport {

    @Autowired RefundService refundService;

    AdminPrincipal owner;

    @BeforeEach
    void setUp() {
        owner = admin(AdminRole.OWNER);
    }

    private UUID refundIdFrom(MvcResult r) throws Exception {
        return UUID.fromString(body(r).get("id").asText());
    }

    // ---------- kalem iadesi
    @Test
    void aPartialRefundCompletesAndNeverTouchesTheStockOrTheOrder() throws Exception {
        Order o = paidOrder(10000, 3); // 30.000 + 5.990 kargo
        UUID item = orderItemId(o.id());
        int onHand = onHand(o.id());
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);

        refundItems(owner, o.number(), itemsBody(item, 1, false), key()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("SUCCEEDED")).andExpect(jsonPath("$.kind").value("ITEMS"))
            .andExpect(jsonPath("$.amountMinor").value(10000)).andExpect(jsonPath("$.shippingMinor").value(0))
            .andExpect(jsonPath("$.items[0].quantity").value(1)).andExpect(jsonPath("$.items[0].restockedQuantity").value(0));

        UUID paymentId = paymentOf(o.id());
        assertThat(paymentStatus(paymentId)).isEqualTo("PARTIALLY_REFUNDED");
        assertThat(refundedMinor(paymentId)).isEqualTo(10000);
        assertThat(refundPendingMinor(paymentId)).isZero();
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        assertThat(onHand(o.id())).isEqualTo(onHand);       // iade stoğa OTOMATİK girmez
        assertThat(returnedMovements(o.id())).isZero();
        assertThat(emailsTo("misafir@example.com", "İadeniz")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from admin_audit_log where action = 'REFUND_REQUESTED'", Integer.class)).isGreaterThanOrEqualTo(1);
    }

    @Test
    void refundingEverythingInPiecesEndsFullyRefundedAndNothingMoreCanBeRefunded() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());
        UUID paymentId = paymentOf(o.id());

        for (int i = 0; i < 3; i++) {
            sandbox.behaveNextRefund(RefundBehavior.INSTANT);
            refundItems(owner, o.number(), itemsBody(item, 1, false), key()).andExpect(status().isCreated()).andExpect(jsonPath("$.amountMinor").value(10000));
        }
        assertThat(paymentStatus(paymentId)).isEqualTo("PARTIALLY_REFUNDED");

        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, o.number(), shippingOnlyBody(), key()).andExpect(status().isCreated()).andExpect(jsonPath("$.amountMinor").value(5990))
            .andExpect(jsonPath("$.shippingMinor").value(5990));
        assertThat(refundedMinor(paymentId)).isEqualTo(o.total());
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");

        refundItems(owner, o.number(), itemsBody(item, 1, false), key()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REFUND_QUANTITY_EXCEEDED"));
        refundItems(owner, o.number(), shippingOnlyBody(), key()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SHIPPING_ALREADY_REFUNDED"));
    }

    @Test
    void shippingIsRefundedAtMostOnceAndOnlyWhenThereWasAFee() throws Exception {
        Order paidFee = paidOrder(10000, 1);
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, paidFee.number(), shippingOnlyBody(), key()).andExpect(status().isCreated());
        refundItems(owner, paidFee.number(), shippingOnlyBody(), key()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SHIPPING_ALREADY_REFUNDED"));

        Order freeShipping = paidOrder(30000, 2); // 60.000 >= eşik: ücretsiz kargo
        refundItems(owner, freeShipping.number(), shippingOnlyBody(), key()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("NO_SHIPPING_FEE"));
        refundItems(owner, freeShipping.number(), "{\"lines\":[],\"includeShipping\":false,\"reason\":\"OTHER\"}", key()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("NOTHING_TO_REFUND"));
    }

    @Test
    void aPendingRefundCompletesThroughTheWebhookAndDuplicateEventsAreIgnored() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID paymentId = paymentOf(o.id());
        MvcResult r = refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING")).andReturn();
        UUID refundId = refundIdFrom(r);
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");
        assertThat(refundPendingMinor(paymentId)).isEqualTo(10000);

        String eventId = evt();
        var delivery = refundEvent(eventId, EventType.REFUND_SUCCEEDED, paymentId, refundId, 10000);
        hook(delivery).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("APPLIED"));
        hook(delivery).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("DUPLICATE"));
        hook(refundEvent(evt(), EventType.REFUND_SUCCEEDED, paymentId, refundId, 10000)).andExpect(jsonPath("$.result").value("IGNORED"));

        assertThat(refundStatus(refundId)).isEqualTo("SUCCEEDED");
        assertThat(paymentStatus(paymentId)).isEqualTo("PARTIALLY_REFUNDED");
        assertThat(refundedMinor(paymentId)).isEqualTo(10000);
        assertThat(refundPendingMinor(paymentId)).isZero();
        assertThat(emailsTo("misafir@example.com", "İadeniz")).isEqualTo(1);
    }

    @Test
    void aRefundAmountMismatchInAWebhookIsNeverAppliedAndIsFlagged() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID paymentId = paymentOf(o.id());
        UUID refundId = refundIdFrom(refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andReturn());

        hook(refundEvent(evt(), EventType.REFUND_SUCCEEDED, paymentId, refundId, 9999)).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(refundStatus(refundId)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select review_reason from payments where id = ?", String.class, paymentId)).isEqualTo("REFUND_AMOUNT_MISMATCH");
    }

    @Test
    void aFailedRefundFreesTheReservedAmountAndTheRefundCanBeRetried() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID item = orderItemId(o.id());
        UUID paymentId = paymentOf(o.id());

        sandbox.behaveNextRefund(RefundBehavior.REJECT);
        refundItems(owner, o.number(), itemsBody(item, 1, false), key()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("FAILED")).andExpect(jsonPath("$.failureCode").value("REFUND_NOT_ALLOWED"));
        assertThat(refundPendingMinor(paymentId)).isZero();
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");

        sandbox.behaveNextRefund(RefundBehavior.INSTANT); // başarısız iade adedi tüketmez: aynı kalem yeniden iade edilebilir
        refundItems(owner, o.number(), itemsBody(item, 2, false), key()).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        assertThat(refundedMinor(paymentId)).isEqualTo(20000);
    }

    @Test
    void aPendingRefundFailingByWebhookIsHandledLikeARejection() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID paymentId = paymentOf(o.id());
        UUID refundId = refundIdFrom(refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andReturn());
        hook(refundEvent(evt(), EventType.REFUND_FAILED, paymentId, refundId, 10000)).andExpect(jsonPath("$.result").value("APPLIED"));
        assertThat(refundStatus(refundId)).isEqualTo("FAILED");
        assertThat(refundPendingMinor(paymentId)).isZero();
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
    }

    @Test
    void aFailureReportedForACompletedRefundDoesNotUndoItButIsFlagged() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID paymentId = paymentOf(o.id());
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        UUID refundId = refundIdFrom(refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andReturn());

        hook(refundEvent(evt(), EventType.REFUND_FAILED, paymentId, refundId, 10000)).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(refundStatus(refundId)).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForObject("select review_reason from payments where id = ?", String.class, paymentId)).isEqualTo("REFUND_STATE_CONFLICT");
    }

    // ---------- belirsiz sonuç, idempotency, eşzamanlılık
    @Test
    void aTimeoutAfterTheProviderCreatedTheRefundResumesWithoutASecondRefund() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID item = orderItemId(o.id());
        UUID paymentId = paymentOf(o.id());
        String key = key();
        sandbox.behaveNextRefund(RefundBehavior.TIMEOUT_AFTER);

        MvcResult first = refundItems(owner, o.number(), itemsBody(item, 1, false), key).andExpect(status().isAccepted())
            .andExpect(jsonPath("$.status").value("INITIATED")).andReturn();
        UUID refundId = refundIdFrom(first);
        assertThat(refundPendingMinor(paymentId)).isEqualTo(10000);      // tutar ayrılı: belirsizken fazladan iade edilemez
        assertThat(sandbox.refundCount()).isEqualTo(1);

        refundItems(owner, o.number(), itemsBody(item, 1, false), key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REFUND_IN_PROGRESS"));
        assertThat(sandbox.refundCount()).isEqualTo(1);

        refundItems(owner, o.number(), itemsBody(item, 1, false), key).andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(refundId.toString())).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(sandbox.refundCount()).isEqualTo(1);                  // sağlayıcı aynı iadeyi döndü
        assertThat(jdbc.queryForObject("select count(*) from refunds where payment_id = ?", Integer.class, paymentId)).isEqualTo(1);
    }

    @Test
    void theSameIdempotencyKeyNeverCreatesASecondRefund() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID item = orderItemId(o.id());
        String key = key();
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, o.number(), itemsBody(item, 1, false), key).andExpect(status().isCreated());
        refundItems(owner, o.number(), itemsBody(item, 1, false), key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCEEDED"));
        assertThat(jdbc.queryForObject("select count(*) from refunds where order_id = ?", Integer.class, o.id())).isEqualTo(1);
        assertThat(refundedMinor(paymentOf(o.id()))).isEqualTo(10000);
    }

    @Test
    void concurrentRefundsWithDifferentKeysAllowExactlyOne() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());

        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    refundService.refundItems(owner, o.number(), List.of(new RefundCalculator.Request(item, 1)), false, RefundReason.OTHER, null, key());
                    return true;
                } catch (ApiException e) {
                    assertThat(e.code()).isEqualTo("REFUND_IN_PROGRESS");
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
        assertThat(jdbc.queryForObject("select count(*) from refunds where order_id = ?", Integer.class, o.id())).isEqualTo(1);
        assertThat(sandbox.refundCount()).isEqualTo(1);
        assertThat(refundPendingMinor(paymentOf(o.id()))).isEqualTo(10000);
    }

    @Test
    void theDatabaseRefusesRefundTotalsAbovePaymentAmount() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID paymentId = paymentOf(o.id());
        assertThatThrownBy(() -> jdbc.update("update payments set refunded_minor = amount_minor + 1 where id = ?", paymentId))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update payments set refunded_minor = amount_minor, refund_pending_minor = 1 where id = ?", paymentId))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---------- kurallar ve yetki
    @Test
    void unpaidOrdersAndMissingKeysAndRolesAreRefused() throws Exception {
        Order unpaid = placeOrder(10000, 1);
        refundItems(owner, unpaid.number(), itemsBody(orderItemId(unpaid.id()), 1, false), key()).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ORDER_NOT_PAID"));

        Order paid = paidOrder(10000, 1);
        String body = itemsBody(orderItemId(paid.id()), 1, false);
        refundItems(owner, paid.number(), body, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        refundItems(owner, paid.number(), body, "kisa").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_IDEMPOTENCY_KEY"));
        refundItems(admin(AdminRole.SUPPORT), paid.number(), body, key()).andExpect(status().isForbidden());
        refundItems(admin(AdminRole.CATALOG_MANAGER), paid.number(), body, key()).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/orders/" + paid.number() + "/refunds").with(csrf()).header("Idempotency-Key", key())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/admin/orders/" + paid.number() + "/refunds").with(user(owner)).header("Idempotency-Key", key())
            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden()); // CSRF yok
        refundItems(owner, "SP-2026-9999999", body, key()).andExpect(status().isNotFound());
        refundItems(owner, paid.number(), itemsBody(UUID.randomUUID(), 1, false), key()).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("REFUND_LINE_UNKNOWN"));
        assertThat(jdbc.queryForObject("select count(*) from refunds where order_id = ?", Integer.class, paid.id())).isZero();

        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(admin(AdminRole.ORDER_MANAGER), paid.number(), body, key()).andExpect(status().isCreated());
    }

    @Test
    void refundsAreListedPerOrder() throws Exception {
        Order o = paidOrder(10000, 2);
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/admin/orders/" + o.number() + "/refunds").with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].status").value("SUCCEEDED"));
    }

    // ---------- ödenmiş siparişin iptali
    @Test
    void cancellingAPaidOrderRefundsEverythingAndFreesTheStock() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID paymentId = paymentOf(o.id());
        int onHand = onHand(o.id());
        assertThat(reserved(o.id())).isEqualTo(3);
        String key = key();
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);

        cancelAndRefund(owner, o.number(), key).andExpect(status().isCreated()).andExpect(jsonPath("$.orderStatus").value("CANCELLED"))
            .andExpect(jsonPath("$.refund.status").value("SUCCEEDED")).andExpect(jsonPath("$.refund.amountMinor").value(o.total()))
            .andExpect(jsonPath("$.refund.reason").value("ORDER_CANCELLED"));

        assertThat(orderStatus(o.id())).isEqualTo("CANCELLED");
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(refundedMinor(paymentId)).isEqualTo(o.total());
        assertThat(reserved(o.id())).isZero();                       // mal depodan çıkmadı: yeniden satılabilir
        assertThat(onHand(o.id())).isEqualTo(onHand);
        assertThat(jdbc.queryForObject("select string_agg(distinct status, ',') from stock_reservations where reference_id = ?", String.class, o.id())).isEqualTo("RELEASED");
        assertThat(jdbc.queryForObject("select actor_type from order_status_history where order_id = ? and to_status = 'CANCELLED'", String.class, o.id())).isEqualTo("ADMIN");
        assertThat(emailsTo("misafir@example.com", "iptal edildi")).isEqualTo(1);
        assertThat(emailsTo("misafir@example.com", "İadeniz")).isEqualTo(1);

        cancelAndRefund(owner, o.number(), key).andExpect(status().isOk()).andExpect(jsonPath("$.refund.status").value("SUCCEEDED")); // idempotent
        assertThat(jdbc.queryForObject("select count(*) from refunds where order_id = ?", Integer.class, o.id())).isEqualTo(1);
    }

    @Test
    void cancellingOnlyRefundsWhatIsLeftAfterEarlierPartialRefunds() throws Exception {
        Order o = paidOrder(10000, 3);
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, true), key()).andExpect(status().isCreated()).andExpect(jsonPath("$.amountMinor").value(15990));
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        cancelAndRefund(owner, o.number(), key()).andExpect(status().isCreated()).andExpect(jsonPath("$.refund.amountMinor").value(20000));
        assertThat(refundedMinor(paymentOf(o.id()))).isEqualTo(o.total());
        assertThat(paymentStatus(paymentOf(o.id()))).isEqualTo("REFUNDED");
    }

    @Test
    void anUnpaidOrderCannotBeCancelledThisWay() throws Exception {
        Order unpaid = placeOrder(10000, 1);
        cancelAndRefund(owner, unpaid.number(), key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_REFUNDABLE_PAYMENT"));
        assertThat(orderStatus(unpaid.id())).isEqualTo("PENDING_PAYMENT");
    }

    @Test
    void aCancelledOrderCannotBeCancelledAgainWithANewKey() throws Exception {
        Order o = paidOrder(10000, 1);
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        cancelAndRefund(owner, o.number(), key()).andExpect(status().isCreated());
        cancelAndRefund(owner, o.number(), key()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_NOT_CANCELLABLE"));
    }

    // ---------- stoğa alma
    @Test
    void refundedGoodsReturnToStockOnlyThroughAnExplicitCappedRestock() throws Exception {
        Order o = paidOrder(10000, 3);
        UUID item = orderItemId(o.id());
        sandbox.behaveNextRefund(RefundBehavior.NORMAL);
        UUID refundId = refundIdFrom(refundItems(owner, o.number(), itemsBody(item, 2, false), key()).andReturn());
        String restock = "{\"lines\":[{\"orderItemId\":\"" + item + "\",\"warehouseId\":\"" + warehouseId + "\",\"quantity\":1}]}";

        // iade tamamlanmadan stoğa alınamaz
        mvc.perform(post("/api/v1/admin/refunds/" + refundId + "/restock").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(restock))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REFUND_NOT_COMPLETED"));

        hook(refundEvent(evt(), EventType.REFUND_SUCCEEDED, paymentOf(o.id()), refundId, 20000)).andExpect(jsonPath("$.result").value("APPLIED"));
        int onHand = onHand(o.id());

        mvc.perform(post("/api/v1/admin/refunds/" + refundId + "/restock").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(restock))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].restockedQuantity").value(1));
        assertThat(onHand(o.id())).isEqualTo(onHand + 1);
        assertThat(returnedMovements(o.id())).isEqualTo(1);

        // iade edilen 2 adedin 2'si stoğa alınabilir; üçüncü olamaz
        mvc.perform(post("/api/v1/admin/refunds/" + refundId + "/restock").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(restock))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].restockedQuantity").value(2));
        mvc.perform(post("/api/v1/admin/refunds/" + refundId + "/restock").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(restock))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESTOCK_NOT_ALLOWED"));
        assertThat(onHand(o.id())).isEqualTo(onHand + 2);
        assertThat(returnedMovements(o.id())).isEqualTo(2);

        // iadede olmayan kalem / başka sipariş kalemi
        mvc.perform(post("/api/v1/admin/refunds/" + refundId + "/restock").with(user(owner)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"lines\":[{\"orderItemId\":\"" + UUID.randomUUID() + "\",\"warehouseId\":\"" + warehouseId + "\",\"quantity\":1}]}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESTOCK_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/admin/refunds/" + refundId + "/restock").with(user(admin(AdminRole.SUPPORT))).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content(restock)).andExpect(status().isForbidden());
    }

    // ---------- inceleme kuyruğu
    private UUID duplicatePayment(Order o) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into payments (id, order_id, provider, idempotency_key, status, amount_minor, currency, needs_review, review_reason) "
            + "values (?, ?, 'sandbox', ?, 'SUCCEEDED', ?, 'TRY', true, 'DUPLICATE_PAYMENT')", id, o.id(), "duplicate-" + UUID.randomUUID(), o.total());
        return id;
    }

    @Test
    void aDuplicatePaymentIsRefundedInFullAndNeverMixedWithItemRefunds() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID original = paymentOf(o.id());
        UUID duplicate = duplicatePayment(o);

        // kalem iadesi, incelemedeki mükerrer ödemeye değil asıl ödemeye gider
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        UUID itemRefund = refundIdFrom(refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated()).andReturn());
        assertThat(jdbc.queryForObject("select payment_id from refunds where id = ?", UUID.class, itemRefund)).isEqualTo(original);

        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        mvc.perform(post("/api/v1/admin/payments/" + duplicate + "/refund-remainder").with(user(owner)).with(csrf()).header("Idempotency-Key", key())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"DUPLICATE_PAYMENT\",\"note\":\"mükerrer tahsilat\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.kind").value("REMAINDER")).andExpect(jsonPath("$.amountMinor").value(o.total()))
            .andExpect(jsonPath("$.items.length()").value(0));
        assertThat(paymentStatus(duplicate)).isEqualTo("REFUNDED");
        assertThat(refundedMinor(duplicate)).isEqualTo(o.total());
    }

    @Test
    void theRemainderRefundIsOnlyForPaymentsUnderReview() throws Exception {
        Order o = paidOrder(10000, 1);
        mvc.perform(post("/api/v1/admin/payments/" + paymentOf(o.id()) + "/refund-remainder").with(user(owner)).with(csrf()).header("Idempotency-Key", key())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"OTHER\"}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REMAINDER_REFUND_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/admin/payments/" + UUID.randomUUID() + "/refund-remainder").with(user(owner)).with(csrf()).header("Idempotency-Key", key())
            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"OTHER\"}")).andExpect(status().isNotFound());
    }

    @Test
    void theReviewQueueListsFlaggedPaymentsAndTheyCanBeResolvedOnce() throws Exception {
        Order o = paidOrder(10000, 1);
        UUID duplicate = duplicatePayment(o);

        mvc.perform(get("/api/v1/admin/payments/review").with(user(owner))).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[?(@.paymentId=='" + duplicate + "')].reviewReason").value("DUPLICATE_PAYMENT"))
            .andExpect(jsonPath("$.items[?(@.paymentId=='" + duplicate + "')].orderNumber").value(o.number()));

        mvc.perform(post("/api/v1/admin/payments/" + duplicate + "/resolve-review").with(user(owner)).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Müşteriyle görüşüldü, iade gerekmiyor\"}")).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select needs_review from payments where id = ?", Boolean.class, duplicate)).isFalse();
        mvc.perform(get("/api/v1/admin/payments/review").with(user(owner))).andExpect(jsonPath("$.items[?(@.paymentId=='" + duplicate + "')]").isEmpty());
        mvc.perform(post("/api/v1/admin/payments/" + duplicate + "/resolve-review").with(user(owner)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"tekrar\"}")).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("NOT_UNDER_REVIEW"));
        mvc.perform(post("/api/v1/admin/payments/" + duplicate + "/resolve-review").with(user(owner)).with(csrf())
            .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\" \"}")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/payments/review").with(user(admin(AdminRole.SUPPORT)))).andExpect(status().isForbidden());
    }

    @Test
    void aSuccessWebhookForAnAlreadyRefundedPaymentIsNotMistakenForALateSuccess() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID paymentId = paymentOf(o.id());
        sandbox.behaveNextRefund(RefundBehavior.NORMAL);
        refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated());
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");

        hook(paymentEvent(evt(), EventType.SUCCEEDED, paymentId, o.total())).andExpect(jsonPath("$.result").value("IGNORED"));
        assertThat(paymentStatus(paymentId)).isEqualTo("REFUND_PENDING");
        assertThat(jdbc.queryForObject("select needs_review from payments where id = ?", Boolean.class, paymentId)).isFalse();
    }
}
