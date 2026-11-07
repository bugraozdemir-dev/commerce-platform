package com.commerce.platform.payments.application;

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
 * Webhook işleme (ADR-0021, ADR-0022). Olay kaydı + işleme TEK işlemdir: işleme hata verirse olay geri alınır ve sağlayıcı yeniden dener.
 * Aynı olay ikinci kez gelirse (benzersiz indeks) işlenmez. Ödeme/iade, sağlayıcıya verdiğimiz kimlikle bulunur.
 */
@Service
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);

    public enum Result { APPLIED, DUPLICATE, IGNORED }

    private final PaymentProviders providers;
    private final PaymentStore store;
    private final PaymentOutcomes paymentOutcomes;
    private final RefundOutcomes refundOutcomes;

    PaymentWebhookService(PaymentProviders providers, PaymentStore store, PaymentOutcomes paymentOutcomes, RefundOutcomes refundOutcomes) {
        this.providers = providers;
        this.store = store;
        this.paymentOutcomes = paymentOutcomes;
        this.refundOutcomes = refundOutcomes;
    }

    @Transactional
    public Result receive(String providerCode, String rawBody, Map<String, String> headers) {
        PaymentProvider provider = providers.byCode(providerCode).orElseThrow(() -> ApiException.notFound("Ödeme sağlayıcısı"));
        PaymentProvider.WebhookEvent event;
        try {
            event = provider.verifyAndParse(rawBody, headers);
        } catch (PaymentProvider.InvalidSignatureException e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_SIGNATURE", "Webhook imzası doğrulanamadı.");
        } catch (PaymentProvider.MalformedWebhookException e) {
            throw ApiException.badRequest("MALFORMED_WEBHOOK", "Webhook gövdesi geçersiz.");
        }

        if (!store.insertEvent(provider.code(), event.eventId(), event.paymentId(), event.type().name(), rawBody)) {
            return Result.DUPLICATE; // aynı olay daha önce işlendi: yeniden işlenmez
        }
        String outcome = process(provider.code(), event);
        store.setEventOutcome(provider.code(), event.eventId(), outcome);
        return "APPLIED".equals(outcome) ? Result.APPLIED : Result.IGNORED;
    }

    private String process(String providerCode, PaymentProvider.WebhookEvent event) {
        if (event.type() == PaymentProvider.EventType.REFUND_SUCCEEDED || event.type() == PaymentProvider.EventType.REFUND_FAILED) {
            if (event.refundId() == null) {
                return "MALFORMED_REFUND_EVENT";
            }
            return refundOutcomes.applyEvent(providerCode, event.refundId(), event.type(), event.amountMinor(), event.currency(), event.providerReference());
        }

        Optional<PaymentStore.Row> found = store.findForUpdate(event.paymentId());
        if (found.isEmpty() || !found.get().provider().equals(providerCode)) {
            log.warn("Bilinmeyen ödeme için webhook alındı (olay {})", event.eventId());
            return "UNKNOWN_PAYMENT";
        }
        PaymentStore.Row payment = found.get();
        if (event.amountMinor() != payment.amountMinor() || !payment.currency().equals(event.currency())) {
            store.setNeedsReview(payment.id(), "AMOUNT_MISMATCH"); // uygulanmaz: tutar bizim kaydımızla uyuşmuyor
            log.warn("Webhook tutarı ödeme kaydıyla uyuşmuyor (ödeme {}, olay {})", payment.id(), event.eventId());
            return "AMOUNT_MISMATCH";
        }
        store.setProviderReferenceIfNull(payment.id(), event.providerReference());
        return switch (event.type()) {
            case SUCCEEDED -> paymentOutcomes.applySuccess(payment);
            case FAILED -> paymentOutcomes.applyFailure(payment, PaymentStatus.FAILED, "FAILED");
            case CANCELLED -> paymentOutcomes.applyFailure(payment, PaymentStatus.CANCELLED, "CANCELLED");
            default -> "IGNORED"; // iade olayları yukarıda işlendi
        };
    }
}
