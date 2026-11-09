package com.commerce.platform.fulfillment.shipments.application;

import com.commerce.platform.fulfillment.shipments.domain.ShippingProvider;
import com.commerce.platform.fulfillment.shipments.infrastructure.ShipmentStore;
import com.commerce.platform.fulfillment.shipments.infrastructure.ShippingProviders;
import com.commerce.platform.shared.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/** Kargo webhook'u (ADR-0027): olay kaydı + uygulama TEK işlem; hata olursa olay geri alınır ve sağlayıcı yeniden dener. Aynı olay ikinci kez işlenmez. */
@Service
public class ShipmentWebhookService {

    public enum Result { APPLIED, DUPLICATE, IGNORED }

    private final ShippingProviders providers;
    private final ShipmentStore store;
    private final ShipmentLifecycle lifecycle;

    ShipmentWebhookService(ShippingProviders providers, ShipmentStore store, ShipmentLifecycle lifecycle) {
        this.providers = providers;
        this.store = store;
        this.lifecycle = lifecycle;
    }

    @Transactional
    public Result receive(String providerCode, String rawBody, Map<String, String> headers) {
        ShippingProvider provider = providers.byCode(providerCode).orElseThrow(() -> ApiException.notFound("Kargo sağlayıcısı"));
        ShippingProvider.WebhookEvent event;
        try {
            event = provider.verifyAndParse(rawBody, headers);
        } catch (ShippingProvider.InvalidSignatureException e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_SIGNATURE", "Webhook imzası doğrulanamadı.");
        } catch (ShippingProvider.MalformedWebhookException e) {
            throw ApiException.badRequest("MALFORMED_WEBHOOK", "Webhook gövdesi geçersiz.");
        }
        if (!store.insertEvent(provider.code(), event.eventId(), event.shipmentId(), event.type().name(), rawBody)) {
            return Result.DUPLICATE;
        }
        String outcome = lifecycle.apply(provider.code(), event);
        store.setEventOutcome(provider.code(), event.eventId(), outcome);
        return "APPLIED".equals(outcome) ? Result.APPLIED : Result.IGNORED;
    }
}
