package com.commerce.platform.payments.application;

import com.commerce.platform.notifications.EmailOutbox;
import com.commerce.platform.orders.OrderPayments;
import com.commerce.platform.payments.domain.PaymentProvider;
import com.commerce.platform.payments.infrastructure.PaymentStore;
import com.commerce.platform.payments.infrastructure.RefundStore;
import com.commerce.platform.shared.MoneyFormat;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bir iade sonucunu uygular (admin akışı, webhook ve uzlaştırma aynı yolu kullanır). Kilit sırası: ÖNCE ödeme satırı, SONRA iade satırı (ADR-0022).
 * Çağıranın açık işleminde çalışır.
 */
@Component
class RefundOutcomes {

    private static final Logger log = LoggerFactory.getLogger(RefundOutcomes.class);

    private final RefundStore refunds;
    private final PaymentStore payments;
    private final OrderPayments orders;
    private final EmailOutbox emails;

    RefundOutcomes(RefundStore refunds, PaymentStore payments, OrderPayments orders, EmailOutbox emails) {
        this.refunds = refunds;
        this.payments = payments;
        this.orders = orders;
        this.emails = emails;
    }

    /** Webhook: iade olayını uygular. providerCode, iadenin ödemesinin sağlayıcısıyla eşleşmeli. */
    @Transactional(propagation = Propagation.MANDATORY)
    String applyEvent(String providerCode, UUID refundId, PaymentProvider.EventType type, long amountMinor, String currency, String providerReference) {
        Optional<RefundStore.Row> found = refunds.find(refundId);
        if (found.isEmpty()) {
            return "UNKNOWN_REFUND";
        }
        PaymentStore.Row payment = payments.findForUpdate(found.get().paymentId()).orElse(null);
        if (payment == null || !payment.provider().equals(providerCode)) {
            return "UNKNOWN_REFUND";
        }
        RefundStore.Row refund = refunds.findForUpdate(refundId).orElseThrow();
        if (refund.amountMinor() != amountMinor || !refund.currency().equals(currency)) {
            payments.setNeedsReview(payment.id(), "REFUND_AMOUNT_MISMATCH"); // uygulanmaz
            log.warn("İade webhook tutarı kayıtla uyuşmuyor (iade {})", refundId);
            return "AMOUNT_MISMATCH";
        }
        return type == PaymentProvider.EventType.REFUND_SUCCEEDED
            ? succeedLocked(payment, refund, providerReference)
            : failLocked(payment, refund, "PROVIDER_REPORTED_FAILURE");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    String succeed(UUID refundId, String providerReference) {
        return withLocks(refundId, (payment, refund) -> succeedLocked(payment, refund, providerReference));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    String fail(UUID refundId, String failureCode) {
        return withLocks(refundId, (payment, refund) -> failLocked(payment, refund, failureCode));
    }

    /** Uzlaştırma: iade hâlâ beklenen durumdaysa sağlayıcının bildirdiği sonucu uygular. true: durum değişti. */
    @Transactional(propagation = Propagation.MANDATORY)
    boolean reconcile(UUID refundId, String expectedStatus, PaymentProvider.RemoteStatus remote) {
        String result = withLocks(refundId, (payment, refund) -> {
            if (!refund.status().equals(expectedStatus)) {
                return "SKIPPED"; // başka bir işlem ilerletti
            }
            return switch (remote) {
                case SUCCEEDED -> succeedLocked(payment, refund, null);
                case FAILED, CANCELLED -> failLocked(payment, refund, "RECONCILED_FAILED");
                case UNKNOWN -> "INITIATED".equals(refund.status()) ? failLocked(payment, refund, "NOT_FOUND_AT_PROVIDER") : "SKIPPED";
                case PENDING -> "SKIPPED";
            };
        });
        return "APPLIED".equals(result);
    }

    // ---------- iç işlemler
    private interface Action {
        String run(PaymentStore.Row payment, RefundStore.Row refund);
    }

    private String withLocks(UUID refundId, Action action) {
        RefundStore.Row peek = refunds.find(refundId).orElseThrow();
        PaymentStore.Row payment = payments.findForUpdate(peek.paymentId()).orElseThrow(); // önce ödeme
        RefundStore.Row refund = refunds.findForUpdate(refundId).orElseThrow();            // sonra iade
        return action.run(payment, refund);
    }

    private String succeedLocked(PaymentStore.Row payment, RefundStore.Row refund, String providerReference) {
        if ("SUCCEEDED".equals(refund.status())) {
            return "ALREADY_SUCCEEDED";
        }
        if ("FAILED".equals(refund.status())) { // başarısız işaretlenmiş iade için sonradan başarı bildirimi: otomatik düzeltme yok
            payments.setNeedsReview(payment.id(), "REFUND_STATE_CONFLICT");
            log.warn("Başarısız iadeye başarı bildirimi geldi (iade {}); incelemeye alındı", refund.id());
            return "IGNORED_TERMINAL";
        }
        if (refunds.succeed(refund.id(), providerReference) != 1) {
            return "ALREADY_FINAL";
        }
        payments.completeRefund(payment.id(), refund.amountMinor());
        payments.recomputeStatus(payment.id());
        orders.byId(refund.orderId()).ifPresent(order -> emails.enqueue(order.contactEmail(), "İadeniz gerçekleştirildi: " + order.orderNumber(),
            "Merhaba,\n\n" + order.orderNumber() + " numaralı siparişiniz için " + MoneyFormat.formatMinor(refund.amountMinor(), refund.currency())
                + " tutarındaki iadeniz ödeme kuruluşuna iletildi. Hesabınıza yansıma süresi bankanıza bağlıdır."));
        return "APPLIED";
    }

    private String failLocked(PaymentStore.Row payment, RefundStore.Row refund, String failureCode) {
        if ("FAILED".equals(refund.status())) {
            return "ALREADY_FINAL";
        }
        if ("SUCCEEDED".equals(refund.status())) { // tamamlanmış iadeye sonradan "başarısız" geldi: sağlayıcı çelişiyor
            payments.setNeedsReview(payment.id(), "REFUND_STATE_CONFLICT");
            log.warn("Tamamlanmış iadeye çelişkili başarısızlık bilgisi geldi (iade {})", refund.id());
            return "IGNORED_TERMINAL";
        }
        if (refunds.fail(refund.id(), failureCode) != 1) {
            return "ALREADY_FINAL";
        }
        payments.releaseRefund(payment.id(), refund.amountMinor()); // ayrılan tutar serbest kalır; yeniden denenebilir
        payments.recomputeStatus(payment.id());
        log.warn("İade başarısız oldu (iade {}, neden {})", refund.id(), failureCode);
        return "APPLIED";
    }
}
