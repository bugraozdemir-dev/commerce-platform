package com.commerce.platform.fulfillment.shipments.api;

import com.commerce.platform.fulfillment.shipments.application.ShipmentWebhookService;
import com.commerce.platform.fulfillment.shipments.domain.ShippingProvider;
import com.commerce.platform.fulfillment.shipments.infrastructure.SandboxShippingProvider;
import com.commerce.platform.fulfillment.shipments.infrastructure.ShipmentStore;
import com.commerce.platform.shared.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** YALNIZCA SANDBOX: gerçek kargo sağlayıcısında bu uçlar yoktur. Olaylar gerçek webhook yolundan (imzalı) geçer. */
@RestController
@RequestMapping("/api/v1/admin/sandbox/shipping")
@Tag(name = "Admin Sandbox")
@PreAuthorize("hasRole('ADMIN_OWNER')")
@ConditionalOnProperty(name = "app.shipping.provider", havingValue = "sandbox", matchIfMissing = true)
class SandboxShippingController {

    record BehaviorRequest(@NotNull SandboxShippingProvider.Behavior behavior) {}

    record EventRequest(@NotNull ShippingProvider.EventType type, @Size(max = 100) String eventId) {}

    private final SandboxShippingProvider sandbox;
    private final ShipmentWebhookService webhooks;
    private final ShipmentStore store;

    SandboxShippingController(SandboxShippingProvider sandbox, ShipmentWebhookService webhooks, ShipmentStore store) {
        this.sandbox = sandbox;
        this.webhooks = webhooks;
        this.store = store;
    }

    @Operation(summary = "Sandbox durumu: sıradaki gönderi oluşturma davranışı ve sağlayıcıdaki gönderi sayısı")
    @GetMapping("/overview")
    Map<String, Object> overview() {
        return Map.of("behavior", sandbox.nextBehavior().name(), "shipmentCount", sandbox.shipmentCount());
    }

    @Operation(summary = "Sıradaki gönderi OLUŞTURMA çağrısının davranışını belirle (tek seferlik)")
    @PutMapping("/behavior")
    ResponseEntity<Void> behavior(@Valid @RequestBody BehaviorRequest body) {
        sandbox.behaveNext(body.behavior());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Gönderi için imzalı kargo olayı gönder (PICKED_UP / DELIVERED); gerçek webhook yolundan geçer. Aynı eventId ile tekrar DUPLICATE döner.")
    @PostMapping("/shipments/{id}/events")
    Map<String, String> event(@PathVariable UUID id, @Valid @RequestBody EventRequest body) {
        ShipmentStore.Row shipment = store.find(id).orElseThrow(() -> ApiException.notFound("Gönderi"));
        String eventId = body.eventId() == null || body.eventId().isBlank() ? "evt-sbx-" + UUID.randomUUID() : body.eventId().trim();
        SandboxShippingProvider.Delivery d = sandbox.delivery(eventId, body.type(), id, shipment.trackingNumber());
        Map<String, String> headers = Map.of("x-sandbox-timestamp", d.timestamp(), "x-sandbox-signature", d.signature());
        return Map.of("eventId", eventId, "result", webhooks.receive(sandbox.code(), d.body(), headers).name());
    }
}
