package com.commerce.platform.payments.application;

import com.commerce.platform.inventory.StockReservations;
import com.commerce.platform.orders.OrderPayments;
import com.commerce.platform.payments.api.SandboxDtos;
import com.commerce.platform.payments.domain.PaymentProvider;
import com.commerce.platform.payments.infrastructure.PaymentStore;
import com.commerce.platform.payments.infrastructure.RefundStore;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider;
import com.commerce.platform.shared.ApiException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.*;

/**
 * Yalnızca sandbox sağlayıcıyla açılan geliştirme araçları (ADR-0024). Olaylar gerçek webhook yolundan (imzalı) geçer.
 * Zaman makinesi işlemleri bilerek doğrudan SQL'dir ve yalnızca bu araçta bulunur.
 */
@Service
@ConditionalOnProperty(name = "app.payments.provider", havingValue = "sandbox", matchIfMissing = true)
public class SandboxToolsService {

    private static final Set<PaymentProvider.EventType> PAYMENT_EVENTS = EnumSet.of(
        PaymentProvider.EventType.SUCCEEDED, PaymentProvider.EventType.FAILED, PaymentProvider.EventType.CANCELLED);
    private static final Set<PaymentProvider.EventType> REFUND_EVENTS = EnumSet.of(
        PaymentProvider.EventType.REFUND_SUCCEEDED, PaymentProvider.EventType.REFUND_FAILED);

    private final SandboxPaymentProvider sandbox;
    private final PaymentWebhookService webhooks;
    private final PaymentStore payments;
    private final RefundStore refunds;
    private final ReconciliationService reconciliation;
    private final OrderPayments orders;
    private final StockReservations reservations;
    private final JdbcTemplate jdbc;

    SandboxToolsService(SandboxPaymentProvider sandbox, PaymentWebhookService webhooks, PaymentStore payments, RefundStore refunds,
                        ReconciliationService reconciliation, OrderPayments orders, StockReservations reservations, JdbcTemplate jdbc) {
        this.sandbox = sandbox;
        this.webhooks = webhooks;
        this.payments = payments;
        this.refunds = refunds;
        this.reconciliation = reconciliation;
        this.orders = orders;
        this.reservations = reservations;
        this.jdbc = jdbc;
    }

    public SandboxDtos.Overview overview() {
        List<SandboxDtos.PaymentRow> paymentRows = jdbc.query("""
            select p.id, o.order_number, p.status, p.amount_minor, p.refunded_minor, p.refund_pending_minor, p.needs_review, p.created_at
              from payments p join orders o on o.id = p.order_id order by p.created_at desc, p.id limit 20""",
            (rs, i) -> new SandboxDtos.PaymentRow(rs.getObject("id", UUID.class), rs.getString("order_number"), rs.getString("status"),
                rs.getLong("amount_minor"), rs.getLong("refunded_minor"), rs.getLong("refund_pending_minor"), rs.getBoolean("needs_review"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()));
        List<SandboxDtos.RefundRow> refundRows = jdbc.query("""
            select r.id, r.payment_id, o.order_number, r.status, r.amount_minor, r.created_at
              from refunds r join orders o on o.id = r.order_id order by r.created_at desc, r.id limit 20""",
            (rs, i) -> new SandboxDtos.RefundRow(rs.getObject("id", UUID.class), rs.getObject("payment_id", UUID.class),
                rs.getString("order_number"), rs.getString("status"), rs.getLong("amount_minor"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()));
        return new SandboxDtos.Overview(sandbox.nextBehavior().name(), sandbox.nextRefundBehavior().name(),
            sandbox.paymentCount(), sandbox.refundCount(), paymentRows, refundRows);
    }

    public void setBehavior(SandboxDtos.BehaviorRequest request) {
        if (request.payment() != null) {
            sandbox.behaveNext(request.payment());
        }
        if (request.refund() != null) {
            sandbox.behaveNextRefund(request.refund());
        }
    }

    public SandboxDtos.EventResult sendPaymentEvent(UUID paymentId, PaymentProvider.EventType type, String eventId, Long amountMinor) {
        if (!PAYMENT_EVENTS.contains(type)) {
            throw ApiException.badRequest("INVALID_EVENT_TYPE", "Ödeme için SUCCEEDED, FAILED ya da CANCELLED gönderilebilir.");
        }
        PaymentStore.Row p = payments.find(paymentId).orElseThrow(() -> ApiException.notFound("Ödeme"));
        String id = eventId == null || eventId.isBlank() ? "evt-sbx-" + UUID.randomUUID() : eventId.trim();
        SandboxPaymentProvider.Delivery d = sandbox.delivery(id, type, paymentId, sandbox.referenceOf(paymentId).orElse("sbx_bilinmiyor"),
            amountMinor == null ? p.amountMinor() : amountMinor, p.currency());
        return new SandboxDtos.EventResult(id, webhooks.receive(sandbox.code(), d.body(), d.headers()).name());
    }

    public SandboxDtos.EventResult sendRefundEvent(UUID refundId, PaymentProvider.EventType type, String eventId, Long amountMinor) {
        if (!REFUND_EVENTS.contains(type)) {
            throw ApiException.badRequest("INVALID_EVENT_TYPE", "İade için REFUND_SUCCEEDED ya da REFUND_FAILED gönderilebilir.");
        }
        RefundStore.Row r = refunds.find(refundId).orElseThrow(() -> ApiException.notFound("İade"));
        String id = eventId == null || eventId.isBlank() ? "evt-sbx-" + UUID.randomUUID() : eventId.trim();
        SandboxPaymentProvider.Delivery d = sandbox.refundDelivery(id, type, r.paymentId(), refundId,
            sandbox.refundReferenceOf(refundId).orElse("sbr_bilinmiyor"), amountMinor == null ? r.amountMinor() : amountMinor, r.currency());
        return new SandboxDtos.EventResult(id, webhooks.receive(sandbox.code(), d.body(), d.headers()).name());
    }

    /** Uzlaştırma denemesi için: sandbox'ın "uzaktaki" ödeme durumunu değiştirir (webhook göndermez). */
    public void setPaymentRemoteStatus(UUID paymentId, PaymentProvider.RemoteStatus status) {
        payments.find(paymentId).orElseThrow(() -> ApiException.notFound("Ödeme"));
        if (sandbox.referenceOf(paymentId).isEmpty()) {
            throw ApiException.conflict("SANDBOX_UNKNOWN_PAYMENT", "Sandbox bu ödemeyi bilmiyor (uygulama yeniden başlamış olabilir).");
        }
        sandbox.setStatus(paymentId, status);
    }

    public void setRefundRemoteStatus(UUID refundId, PaymentProvider.RemoteStatus status) {
        refunds.find(refundId).orElseThrow(() -> ApiException.notFound("İade"));
        if (sandbox.refundReferenceOf(refundId).isEmpty()) {
            throw ApiException.conflict("SANDBOX_UNKNOWN_REFUND", "Sandbox bu iadeyi bilmiyor (uygulama yeniden başlamış olabilir).");
        }
        sandbox.setRefundStatus(refundId, status);
    }

    // ---------- zaman makinesi (yalnızca sandbox)
    public void agePayment(UUID paymentId) {
        if (jdbc.update("update payments set created_at = now() - interval '1 hour', updated_at = now() where id = ?", paymentId) == 0) {
            throw ApiException.notFound("Ödeme");
        }
    }

    public void ageRefund(UUID refundId) {
        if (jdbc.update("update refunds set created_at = now() - interval '1 hour', updated_at = now() where id = ?", refundId) == 0) {
            throw ApiException.notFound("İade");
        }
    }

    /** Ödeme bekleyen siparişin rezervasyon penceresini geçmişe çeker: otomatik iptal ve süre dolumu denenebilir. */
    public void expireOrderWindow(String orderNumber) {
        if (jdbc.update("update orders set reservation_expires_at = now() - interval '1 minute', updated_at = now() "
            + "where order_number = ? and status = 'PENDING_PAYMENT'", orderNumber) == 0) {
            throw ApiException.conflict("NOT_APPLICABLE", "Yalnızca ödeme bekleyen sipariş için geçerlidir.");
        }
        jdbc.update("update stock_reservations set expires_at = now() - interval '1 minute', updated_at = now() "
            + "where status = 'ACTIVE' and reference_id = (select id from orders where order_number = ?)", orderNumber);
    }

    // ---------- işleri hemen çalıştır
    public Map<String, Integer> reconcile() {
        int paymentCount = reconciliation.reconcilePayments();
        int refundCount = reconciliation.reconcileRefunds();
        return Map.of("payments", paymentCount, "refunds", refundCount);
    }

    public Map<String, Integer> expire() {
        int cancelled = orders.runAutoCancel();
        int expired = reservations.expireDue();
        return Map.of("ordersCancelled", cancelled, "reservationsExpired", expired);
    }
}
