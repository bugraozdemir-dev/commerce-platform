package com.commerce.platform.payments.application;

import com.commerce.platform.orders.OrderPayments;
import com.commerce.platform.payments.domain.PaymentStatus;
import com.commerce.platform.payments.infrastructure.PaymentStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Bir ödeme sonucunu (başarı/başarısızlık) uygular. Webhook ve uzlaştırma aynı yolu kullanır. Çağıranın açık işleminde, ödeme satırı kilitliyken çalışır. */
@Component
class PaymentOutcomes {

    private static final Logger log = LoggerFactory.getLogger(PaymentOutcomes.class);

    private final PaymentStore store;
    private final OrderPayments orders;

    PaymentOutcomes(PaymentStore store, OrderPayments orders) {
        this.store = store;
        this.orders = orders;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    String applySuccess(PaymentStore.Row payment) {
        PaymentStatus current = PaymentStatus.valueOf(payment.status());
        if (current == PaymentStatus.SUCCEEDED || current == PaymentStatus.REFUND_PENDING
            || current == PaymentStatus.PARTIALLY_REFUNDED || current == PaymentStatus.REFUNDED) {
            return "ALREADY_SUCCEEDED"; // iade süreçleri başarılı ödemenin devamıdır; durum geri çevrilmez
        }
        if (!current.canTransitionTo(PaymentStatus.SUCCEEDED)) {
            return "IGNORED_TERMINAL";
        }
        String review = (current == PaymentStatus.FAILED || current == PaymentStatus.CANCELLED) ? "LATE_SUCCESS" : null;
        store.transition(payment.id(), current, PaymentStatus.SUCCEEDED, null);

        switch (orders.confirmPaid(payment.orderId())) {
            case CONFIRMED -> { /* beklenen yol */ }
            case ALREADY_CONFIRMED -> review = "DUPLICATE_PAYMENT";
            case ORDER_CANCELLED -> review = "PAID_CANCELLED_ORDER";
            case RESERVATION_LOST -> review = "PAID_ORDER_NOT_CONFIRMABLE";
        }
        if (review != null) { // para alındı ama sipariş akışı tutarsız: admin incelemesi ve iadesi gerekir (ADR-0022)
            store.setNeedsReview(payment.id(), review);
            log.warn("Ödeme incelemeye alındı (ödeme {}, sipariş {}, neden {})", payment.id(), payment.orderId(), review);
        }
        return "APPLIED";
    }

    @Transactional(propagation = Propagation.MANDATORY)
    String applyFailure(PaymentStore.Row payment, PaymentStatus target, String code) {
        PaymentStatus current = PaymentStatus.valueOf(payment.status());
        if (current.isActive()) {
            store.transition(payment.id(), current, target, code);
            orders.endPaymentAttempt(payment.orderId()); // bekleme kalkar; müşteri süre içinde yeniden deneyebilir
            return "APPLIED";
        }
        if (current == PaymentStatus.FAILED || current == PaymentStatus.CANCELLED) {
            return "ALREADY_FINAL";
        }
        store.setNeedsReview(payment.id(), "CONFLICTING_FAILURE"); // başarılı ödemeye sonradan "başarısız" geldi: sağlayıcı çelişiyor
        log.warn("Başarılı ödemeye çelişkili başarısızlık bilgisi geldi (ödeme {})", payment.id());
        return "IGNORED_TERMINAL";
    }
}
