package com.commerce.platform.payments.domain;

import java.util.Map;
import java.util.UUID;

/**
 * Ödeme sağlayıcısı adaptörü (ADR-0021, ADR-0022). Sağlayıcıya özgü her şey (adresler, imza biçimi, alan adları) adaptörün içindedir; uygulama bu
 * arayüzle konuşur. Tüm "oluşturma" çağrıları idempotenttir: aynı kimlikle tekrar çağrı yeni kayıt açmaz.
 */
public interface PaymentProvider {

    String code();

    /** Aynı paymentId ile tekrar çağrı yeni ödeme açmaz, mevcut ödemeyi döner. Ağ/zaman aşımı: ProviderUnavailableException. */
    CreateResult create(CreateRequest request);

    /** providerReference null olabilir (oluşturma yanıtı kaybolduysa): sağlayıcı kendi ödemesini bizim paymentId'mizle bulabilmelidir. */
    StatusResult status(UUID paymentId, String providerReference);

    /** Aynı refundId ile tekrar çağrı yeni iade açmaz. Ağ/zaman aşımı: ProviderUnavailableException. */
    RefundResult refund(RefundRequest request);

    StatusResult refundStatus(UUID refundId, String providerRefundReference);

    /** İmzayı doğrular ve olayı çözer. headers: küçük harfli anahtarlar. */
    WebhookEvent verifyAndParse(String rawBody, Map<String, String> headers);

    record CreateRequest(UUID paymentId, long amountMinor, String currency, String orderNumber, String customerEmail, String returnUrl) {}

    sealed interface CreateResult permits Created, Rejected {}

    /** redirectUrl: müşterinin ödemeyi tamamlayacağı sağlayıcı sayfası. */
    record Created(String providerReference, String redirectUrl) implements CreateResult {}

    /** Sağlayıcı isteği kesin olarak reddetti (ödeme oluşmadı). */
    record Rejected(String code) implements CreateResult {}

    record RefundRequest(UUID refundId, UUID paymentId, String providerReference, long amountMinor, String currency) {}

    sealed interface RefundResult permits RefundAccepted, RefundRejected {}

    /** completed: sağlayıcı iadeyi eşzamanlı tamamladı (aksi hâlde sonuç webhook ile ya da uzlaştırmayla gelir). */
    record RefundAccepted(String providerRefundReference, boolean completed) implements RefundResult {}

    record RefundRejected(String code) implements RefundResult {}

    enum EventType { SUCCEEDED, FAILED, CANCELLED, REFUND_SUCCEEDED, REFUND_FAILED }

    /** paymentId: sağlayıcıya verdiğimiz ödeme referansı. refundId: yalnızca iade olaylarında. */
    record WebhookEvent(String eventId, EventType type, UUID paymentId, UUID refundId, String providerReference,
                        long amountMinor, String currency) {}

    enum RemoteStatus { PENDING, SUCCEEDED, FAILED, CANCELLED, UNKNOWN }

    record StatusResult(RemoteStatus status) {}

    class ProviderUnavailableException extends RuntimeException {
        public ProviderUnavailableException(String message) {
            super(message);
        }
    }

    class InvalidSignatureException extends RuntimeException {
        public InvalidSignatureException(String message) {
            super(message);
        }
    }

    class MalformedWebhookException extends RuntimeException {
        public MalformedWebhookException(String message) {
            super(message);
        }
    }
}
