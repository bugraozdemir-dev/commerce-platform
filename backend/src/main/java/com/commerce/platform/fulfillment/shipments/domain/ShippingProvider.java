package com.commerce.platform.fulfillment.shipments.domain;

import com.commerce.platform.shared.PostalAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Kargo sağlayıcısı adaptörü (ADR-0027). Sağlayıcıya özgü her şey adaptörün içindedir. create, shipmentId ile idempotenttir. */
public interface ShippingProvider {

    String code();

    CreateResult create(CreateRequest request);

    /** En iyi çaba: sağlayıcıdaki gönderiyi iptal eder. */
    void cancel(UUID shipmentId, String providerReference);

    /** İmzayı doğrular ve olayı çözer. headers: küçük harfli anahtarlar. */
    WebhookEvent verifyAndParse(String rawBody, Map<String, String> headers);

    record Parcel(String sku, String name, int quantity) {}

    record CreateRequest(UUID shipmentId, String orderNumber, String carrierCode, PostalAddress recipient, String contactEmail, List<Parcel> parcels) {}

    sealed interface CreateResult permits Created, Rejected {}

    record Created(String providerReference, String trackingNumber, String labelUrl) implements CreateResult {}

    record Rejected(String code) implements CreateResult {}

    enum EventType { PICKED_UP, DELIVERED }

    record WebhookEvent(String eventId, EventType type, UUID shipmentId, String trackingNumber) {}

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
