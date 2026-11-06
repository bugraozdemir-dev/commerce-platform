package com.commerce.platform.payments.domain;

import java.util.Map;
import java.util.UUID;

/**
 * Ödeme sağlayıcısı adaptörü (ADR-0021). Sağlayıcıya özgü her şey (adresler, imza biçimi, alan adları) adaptörün içindedir; uygulama bu
 * arayüzle konuşur. İade işlemleri 4b'de eklenecek.
 */
public interface PaymentProvider {

    String code();

    /** İdempotenttir: aynı paymentId ile tekrar çağrı yeni ödeme açmaz, mevcut ödemeyi döner. Ağ/zaman aşımı: ProviderUnavailableException. */
    CreateResult create(CreateRequest request);

    StatusResult status(String providerReference);

    /** İmzayı doğrular ve olayı çözer. headers: küçük harfli anahtarlar. */
    WebhookEvent verifyAndParse(String rawBody, Map<String, String> headers);

    record CreateRequest(UUID paymentId, long amountMinor, String currency, String orderNumber, String customerEmail, String returnUrl) {}

    sealed interface CreateResult permits Created, Rejected {}

    /** redirectUrl: müşterinin ödemeyi tamamlayacağı sağlayıcı sayfası. */
    record Created(String providerReference, String redirectUrl) implements CreateResult {}

    /** Sağlayıcı isteği kesin olarak reddetti (ödeme oluşmadı). */
    record Rejected(String code) implements CreateResult {}

    enum EventType { SUCCEEDED, FAILED, CANCELLED }

    /** paymentId: sağlayıcıya verdiğimiz referans (yanıt kaybolsa da ödemeyi buluruz). */
    record WebhookEvent(String eventId, EventType type, UUID paymentId, String providerReference, long amountMinor, String currency) {}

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
