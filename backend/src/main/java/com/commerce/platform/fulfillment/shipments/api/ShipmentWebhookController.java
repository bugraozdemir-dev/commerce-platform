package com.commerce.platform.fulfillment.shipments.api;

import com.commerce.platform.fulfillment.shipments.application.ShipmentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@RestController
@Tag(name = "Shipping Webhooks")
class ShipmentWebhookController {

    private final ShipmentWebhookService webhooks;

    ShipmentWebhookController(ShipmentWebhookService webhooks) {
        this.webhooks = webhooks;
    }

    @Operation(summary = "Kargo webhook alıcısı (CSRF dışı; kimlik doğrulama imza iledir). 401 imza hatası, 400 bozuk gövde, 404 bilinmeyen sağlayıcı. Tekrar eden olay 200 DUPLICATE.")
    @PostMapping("/api/v1/shipping/webhooks/{provider}")
    ResponseEntity<Map<String, String>> receive(@PathVariable String provider, @RequestBody String rawBody, @RequestHeader HttpHeaders headers) {
        Map<String, String> lower = new HashMap<>();
        headers.forEach((name, values) -> {
            if (!values.isEmpty()) {
                lower.put(name.toLowerCase(Locale.ROOT), values.get(0));
            }
        });
        return ResponseEntity.ok(Map.of("result", webhooks.receive(provider, rawBody, lower).name()));
    }
}
