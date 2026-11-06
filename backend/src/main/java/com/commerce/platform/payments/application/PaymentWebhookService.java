package com.commerce.platform.payments.application;

import com.commerce.platform.orders.OrderPayments;
import com.commerce.platform.payments.domain.PaymentProvider;
import com.commerce.platform.payments.domain.PaymentStatus;
import com.commerce.platform.payments.infrastructure.PaymentProviders;
import com.commerce.platform.payments.infrastructure.PaymentStore;
import com.commerce.platform.shared.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Optional;

/**
 * Webhook işleme (ADR-0021). Olay kaydı + işleme TEK işlemdir: işleme hata verirse olay geri alınır ve sağlayıcı yeniden dener.
 * Aynı olay ikinci kez gelirse (benzersiz indeks) işlenmez. Ödeme, sağlayıcıya verdiğimiz paymentId ile bulunur.
 */
@Service
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);

    public enum Result { APPLIED, DUPLICATE, IGNORED }

    private final PaymentProviders providers;
    private final PaymentStore store;
    private final OrderPayments orders;

    PaymentWebhookService(PaymentProviders providers, PaymentStore store, OrderPayments orders) {
        this.providers = providers;
        this.store = store;
        this.orders = orders;
    }

    @Transactional
    public Result receive(String providerCode, String rawBody, Map<String, String> headers) {
        PaymentProvider provider = providers.byCode(providerCode).orElseThrow(() -> ApiException.notFound("Ödeme sağlayıcısı"));
        PaymentProvider.WebhookEvent event;
        try {
            event = provider.verifyAndParse(rawBody, headers);
        } catch (PaymentProvider.InvalidSignatureException e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_SIGNATURE", "Webhook imzası doğrulanamadı.");
        } catch (PaymentProvider.MalformedWebhookException e) {
            throw ApiException.badRequest("MALFORMED_WEBHOOK", "Webhook gövdesi geçersiz.");
        }

        if (!store.insertEvent(provider.code(), event.eventId(), event.paymentId(), event.type().name(), rawBody)) {
            return Result.DUPLICATE; // aynı olay daha önce işlendi: yeniden işlenmez
        }
        String outcome = process(provider.code(), event);
        store.setEventOutcome(provider.code(), event.eventId(), outcome);
        return "APPLIED".equals(outcome) ? Result.APPLIED : Result.IGNORED;
    }

    private String process(String providerCode, PaymentProvider.WebhookEvent event) {
        Optional<PaymentStore.Row> found = store.findForUpdate(event.paymentId());
        if (found.isEmpty() || !found.get().provider().equals(providerCode)) {
            log.warn("Bilinmeyen ödeme için webhook alındı (olay {})", event.eventId());
            return "UNKNOWN_PAYMENT";
        }
        PaymentStore.Row payment = found.get();
        if (event.amountMinor() != payment.amountMinor() || !payment.currency().equals(event.currency())) {
            store.setNeedsReview(payment.id(), "AMOUNT_MISMATCH"); // uygulanmaz: tutar bizim kaydımızla uyuşmuyor
            log.warn("Webhook tutarı ödeme kaydıyla uyuşmuyor (ödeme {}, olay {})", payment.id(), event.eventId());
            return "AMOUNT_MISMATCH";
        }
        store.setProviderReferenceIfNull(payment.id(), event.providerReference());
        return switch (event.type()) {
            case SUCCEEDED -> applySuccess(payment);
            case FAILED, CANCELLED -> applyFailure(payment, event.type());
        };
    }

    private String applySuccess(PaymentStore.Row payment) {
        PaymentStatus current = PaymentStatus.valueOf(payment.status());
        if (current == PaymentStatus.SUCCEEDED) {
            return "ALREADY_SUCCEEDED";
        }
        if (!current.canTransitionTo(PaymentStatus.SUCCEEDED)) {
            return "IGNORED_TERMINAL"; // iade süreci vb.
        }
        String review = (current == PaymentStatus.FAILED || current == PaymentStatus.CANCELLED) ? "LATE_SUCCESS" : null;
        store.transition(payment.id(), current, PaymentStatus.SUCCEEDED, null);

        switch (orders.confirmPaid(payment.orderId())) {
            case CONFIRMED -> { /* beklenen yol */ }
            case ALREADY_CONFIRMED -> review = "DUPLICATE_PAYMENT";
            case ORDER_CANCELLED -> review = "PAID_CANCELLED_ORDER";
            case RESERVATION_LOST -> review = "PAID_ORDER_NOT_CONFIRMABLE";
        }
        if (review != null) { // para alındı ama sipariş akışı tutarsız: iade/inceleme gerekir (4b)
            store.setNeedsReview(payment.id(), review);
            log.warn("Ödeme incelemeye alındı (ödeme {}, sipariş {}, neden {})", payment.id(), payment.orderId(), review);
        }
        return "APPLIED";
    }

    private String applyFailure(PaymentStore.Row payment, PaymentProvider.EventType type) {
        PaymentStatus current = PaymentStatus.valueOf(payment.status());
        PaymentStatus target = type == PaymentProvider.EventType.FAILED ? PaymentStatus.FAILED : PaymentStatus.CANCELLED;
        if (current.isActive()) {
            store.transition(payment.id(), current, target, type.name());
            orders.endPaymentAttempt(payment.orderId()); // bekleme kalkar; müşteri süre içinde yeniden deneyebilir
            return "APPLIED";
        }
        if (current == PaymentStatus.FAILED || current == PaymentStatus.CANCELLED) {
            return "ALREADY_FINAL";
        }
        store.setNeedsReview(payment.id(), "CONFLICTING_FAILURE"); // başarılı ödemeye sonradan "başarısız" geldi: sağlayıcı çelişiyor
        log.warn("Başarılı ödemeye çelişkili başarısızlık olayı geldi (ödeme {})", payment.id());
        return "IGNORED_TERMINAL";
    }
}
