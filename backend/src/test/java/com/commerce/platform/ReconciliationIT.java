package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.payments.application.ReconciliationService;
import com.commerce.platform.payments.domain.PaymentProvider.RemoteStatus;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.Behavior;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider.RefundBehavior;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainersConfig.class, CapturingMailConfig.class})
class ReconciliationIT extends PaymentFlowSupport {

    @Autowired ReconciliationService reconciliation;

    AdminPrincipal owner;

    @BeforeEach
    void setUp() {
        owner = admin(AdminRole.OWNER);
    }

    private void ageOfPayment(UUID paymentId, String interval) {
        jdbc.update("update payments set created_at = now() - interval '" + interval + "' where id = ?", paymentId);
    }

    private void ageOfRefund(UUID refundId, String interval) {
        jdbc.update("update refunds set created_at = now() - interval '" + interval + "' where id = ?", refundId);
    }

    private String reservationStatus(UUID orderId) {
        return jdbc.queryForObject("select string_agg(distinct status, ',') from stock_reservations where reference_id = ?", String.class, orderId);
    }

    // ---------- ödemeler
    @Test
    void aLostResponseWhereTheProviderActuallyChargedIsResolvedByReconciliation() throws Exception {
        Order o = placeOrder(10000, 1);
        sandbox.behaveNext(Behavior.TIMEOUT_AFTER_CREATE);
        pay(o, key()).andExpect(status().isAccepted());
        UUID paymentId = paymentOf(o.id());
        assertThat(paymentStatus(paymentId)).isEqualTo("INITIATED");

        sandbox.setStatus(paymentId, RemoteStatus.SUCCEEDED); // sağlayıcıda ödeme alınmış, webhook ve yanıt ulaşmadı
        ageOfPayment(paymentId, "1 hour");
        assertThat(reconciliation.reconcilePayments()).isEqualTo(1);

        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        assertThat(orderStatus(o.id())).isEqualTo("CONFIRMED");
        assertThat(reservationStatus(o.id())).isEqualTo("COMMITTED");
        assertThat(jdbc.queryForObject("select needs_review from payments where id = ?", Boolean.class, paymentId)).isFalse();
        assertThat(emailsTo("misafir@example.com", "Ödemeniz alındı")).isEqualTo(1);
        assertThat(reconciliation.reconcilePayments()).isZero(); // tekrar çalıştırmak zararsız
    }

    @Test
    void aPaymentTheProviderReportsAsFailedFreesTheOrderForARetry() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        sandbox.setStatus(paymentId, RemoteStatus.FAILED);
        ageOfPayment(paymentId, "1 hour");

        assertThat(reconciliation.reconcilePayments()).isEqualTo(1);
        assertThat(paymentStatus(paymentId)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select failure_code from payments where id = ?", String.class, paymentId)).isEqualTo("RECONCILED_FAILED");
        assertThat(orderStatus(o.id())).isEqualTo("PENDING_PAYMENT");
        assertThat(jdbc.queryForObject("select payment_started_at is null from orders where id = ?", Boolean.class, o.id())).isTrue();
        pay(o, key()).andExpect(status().isCreated());
    }

    @Test
    void anInitiatedPaymentUnknownToTheProviderFailsAndAllowsARetry() throws Exception {
        Order o = placeOrder(10000, 1);
        sandbox.behaveNext(Behavior.TIMEOUT_BEFORE_CREATE);
        pay(o, key()).andExpect(status().isAccepted());
        UUID paymentId = paymentOf(o.id());
        ageOfPayment(paymentId, "1 hour");

        assertThat(reconciliation.reconcilePayments()).isEqualTo(1);
        assertThat(paymentStatus(paymentId)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select failure_code from payments where id = ?", String.class, paymentId)).isEqualTo("NOT_FOUND_AT_PROVIDER");
        pay(o, key()).andExpect(status().isCreated());
    }

    @Test
    void freshOrStillPendingPaymentsAreLeftAlone() throws Exception {
        Order fresh = placeOrder(10000, 1);
        sandbox.behaveNext(Behavior.TIMEOUT_BEFORE_CREATE);
        pay(fresh, key()).andExpect(status().isAccepted());
        UUID freshId = paymentOf(fresh.id());
        assertThat(reconciliation.reconcilePayments()).isZero();   // 10 dakikadan genç
        assertThat(paymentStatus(freshId)).isEqualTo("INITIATED");

        Order pending = placeOrder(10000, 1);
        pay(pending, key()).andExpect(status().isCreated());
        UUID pendingId = paymentOf(pending.id());
        ageOfPayment(pendingId, "1 hour");
        assertThat(reconciliation.reconcilePayments()).isZero();   // sağlayıcıda hâlâ PENDING, 24 saatten genç
        assertThat(paymentStatus(pendingId)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select needs_review from payments where id = ?", Boolean.class, pendingId)).isFalse();
    }

    @Test
    void aPaymentPendingForTooLongIsFlaggedForReviewOnce() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        ageOfPayment(paymentId, "25 hours");

        assertThat(reconciliation.reconcilePayments()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select review_reason from payments where id = ?", String.class, paymentId)).isEqualTo("STALE_PENDING");
        assertThat(reconciliation.reconcilePayments()).isZero();
        assertThat(paymentStatus(paymentId)).isEqualTo("PENDING");
    }

    @Test
    void aPendingPaymentTheProviderDoesNotKnowIsFlaggedNotFailed() throws Exception {
        Order o = placeOrder(10000, 1);
        pay(o, key()).andExpect(status().isCreated());
        UUID paymentId = paymentOf(o.id());
        sandbox.reset(); // sağlayıcının kaydı kayboldu (bellek sıfırlandı)
        ageOfPayment(paymentId, "1 hour");

        assertThat(reconciliation.reconcilePayments()).isEqualTo(1);
        assertThat(paymentStatus(paymentId)).isEqualTo("PENDING");   // para hareketi olmuş olabilir: otomatik başarısız sayılmaz
        assertThat(jdbc.queryForObject("select review_reason from payments where id = ?", String.class, paymentId)).isEqualTo("UNKNOWN_AT_PROVIDER");
    }

    // ---------- iadeler
    @Test
    void aPendingRefundThatTheProviderCompletedIsResolved() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID paymentId = paymentOf(o.id());
        MvcResult r = refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING")).andReturn();
        UUID refundId = UUID.fromString(body(r).get("id").asText());
        sandbox.setRefundStatus(refundId, RemoteStatus.SUCCEEDED);
        ageOfRefund(refundId, "1 hour");

        assertThat(reconciliation.reconcileRefunds()).isEqualTo(1);
        assertThat(refundStatus(refundId)).isEqualTo("SUCCEEDED");
        assertThat(paymentStatus(paymentId)).isEqualTo("PARTIALLY_REFUNDED");
        assertThat(refundedMinor(paymentId)).isEqualTo(10000);
        assertThat(refundPendingMinor(paymentId)).isZero();
        assertThat(emailsTo("misafir@example.com", "İadeniz")).isEqualTo(1);
    }

    @Test
    void aRefundTheProviderNeverReceivedFailsAndFreesTheAmount() throws Exception {
        Order o = paidOrder(10000, 2);
        UUID paymentId = paymentOf(o.id());
        sandbox.behaveNextRefund(RefundBehavior.TIMEOUT_BEFORE);
        MvcResult r = refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isAccepted()).andReturn();
        UUID refundId = UUID.fromString(body(r).get("id").asText());
        assertThat(refundPendingMinor(paymentId)).isEqualTo(10000);
        ageOfRefund(refundId, "1 hour");

        assertThat(reconciliation.reconcileRefunds()).isEqualTo(1);
        assertThat(refundStatus(refundId)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select failure_code from refunds where id = ?", String.class, refundId)).isEqualTo("NOT_FOUND_AT_PROVIDER");
        assertThat(refundPendingMinor(paymentId)).isZero();
        assertThat(paymentStatus(paymentId)).isEqualTo("SUCCEEDED");
        sandbox.behaveNextRefund(RefundBehavior.INSTANT);
        refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated()); // yeniden denenebilir
    }

    @Test
    void aRefundStillPendingAtTheProviderStaysPending() throws Exception {
        Order o = paidOrder(10000, 2);
        MvcResult r = refundItems(owner, o.number(), itemsBody(orderItemId(o.id()), 1, false), key()).andExpect(status().isCreated()).andReturn();
        UUID refundId = UUID.fromString(body(r).get("id").asText());
        ageOfRefund(refundId, "1 hour");
        assertThat(reconciliation.reconcileRefunds()).isZero();
        assertThat(refundStatus(refundId)).isEqualTo("PENDING");
    }
}
