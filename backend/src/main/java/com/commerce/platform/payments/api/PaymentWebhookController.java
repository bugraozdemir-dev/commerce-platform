package com.commerce.platform.payments.api;

import com.commerce.platform.payments.application.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@RestController
@Tag(name = "Payment Webhooks")
class PaymentWebhookController {

    private final PaymentWebhookService webhooks;

    PaymentWebhookController(PaymentWebhookService webhooks) {
        this.webhooks = webhooks;
    }

    @Operation(summary = "Sağlayıcı webhook alıcısı (CSRF dışı; kimlik doğrulama imza iledir). 401 imza hatası, 400 bozuk gövde, 404 bilinmeyen sağlayıcı. "
        + "Tekrar eden olay 200 DUPLICATE döner ve yeniden işlenmez.")
    @PostMapping("/api/v1/payments/webhooks/{provider}")
    ResponseEntity<Map<String, String>> receive(@PathVariable String provider, @RequestBody String rawBody, @RequestHeader HttpHeaders headers) {
        Map<String, String> lower = new HashMap<>(); // imza ham gövde üzerinde hesaplandığı için gövde olduğu gibi (String) alınır
        headers.forEach((name, values) -> {
            if (!values.isEmpty()) {
                lower.put(name.toLowerCase(Locale.ROOT), values.get(0));
            }
        });
        return ResponseEntity.ok(Map.of("result", webhooks.receive(provider, rawBody, lower).name()));
    }
}
