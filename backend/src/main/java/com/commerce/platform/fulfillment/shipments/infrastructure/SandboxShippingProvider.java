package com.commerce.platform.fulfillment.shipments.infrastructure;

import com.commerce.platform.fulfillment.shipments.domain.ShippingProvider;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Sahte (sandbox) kargo sağlayıcısı: gerçek gönderi YOKTUR; durum bellekte tutulur. Webhook imzası ödemedeki gibi:
 * HMAC-SHA256 hex(secret, timestamp + "." + body), başlıklar X-Sandbox-Timestamp ve X-Sandbox-Signature, 5 dk tolerans.
 */
@Component
@ConditionalOnProperty(name = "app.shipping.provider", havingValue = "sandbox", matchIfMissing = true)
public class SandboxShippingProvider implements ShippingProvider {

    public enum Behavior { NORMAL, REJECT, TIMEOUT_BEFORE, TIMEOUT_AFTER }

    public record Delivery(String body, String timestamp, String signature) {}

    private record Stored(String reference, String tracking) {}

    private static final long TOLERANCE_SECONDS = 300;

    private final ObjectMapper mapper;
    private final String secret;
    private final Map<UUID, Stored> shipments = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> cancelled = new ConcurrentHashMap<>();
    private volatile Behavior next = Behavior.NORMAL;

    SandboxShippingProvider(ObjectMapper mapper, @Value("${app.shipping.sandbox.webhook-secret}") String secret) {
        this.mapper = mapper;
        this.secret = secret;
    }

    @Override
    public String code() {
        return "sandbox";
    }

    @Override
    public synchronized CreateResult create(CreateRequest r) {
        Stored existing = shipments.get(r.shipmentId());
        if (existing != null) { // idempotent
            return new Created(existing.reference(), existing.tracking(), label(existing.reference()));
        }
        Behavior behavior = next;
        next = Behavior.NORMAL;
        switch (behavior) {
            case TIMEOUT_BEFORE -> throw new ProviderUnavailableException("sandbox: zaman aşımı (istek ulaşmadı)");
            case REJECT -> {
                return new Rejected("ADDRESS_NOT_SERVICEABLE");
            }
            default -> { /* NORMAL ve TIMEOUT_AFTER: gönderi oluşur */ }
        }
        Stored stored = new Stored("sbs_" + UUID.randomUUID().toString().replace("-", ""),
            "SBX" + String.format("%010d", ThreadLocalRandom.current().nextLong(10_000_000_000L)));
        shipments.put(r.shipmentId(), stored);
        if (behavior == Behavior.TIMEOUT_AFTER) {
            throw new ProviderUnavailableException("sandbox: zaman aşımı (gönderi oluştu, yanıt kayboldu)");
        }
        return new Created(stored.reference(), stored.tracking(), label(stored.reference()));
    }

    @Override
    public void cancel(UUID shipmentId, String providerReference) {
        cancelled.put(shipmentId, true);
    }

    @Override
    public WebhookEvent verifyAndParse(String rawBody, Map<String, String> headers) {
        String timestamp = headers.get("x-sandbox-timestamp");
        String signature = headers.get("x-sandbox-signature");
        if (timestamp == null || signature == null) {
            throw new InvalidSignatureException("imza başlıkları eksik");
        }
        long epoch;
        try {
            epoch = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            throw new InvalidSignatureException("zaman damgası geçersiz");
        }
        if (Math.abs(Instant.now().getEpochSecond() - epoch) > TOLERANCE_SECONDS) {
            throw new InvalidSignatureException("zaman damgası tolerans dışında");
        }
        if (!MessageDigest.isEqual(sign(timestamp, rawBody).getBytes(StandardCharsets.UTF_8), signature.toLowerCase().getBytes(StandardCharsets.UTF_8))) {
            throw new InvalidSignatureException("imza uyuşmuyor");
        }
        try {
            JsonNode n = mapper.readTree(rawBody);
            String eventId = n.path("eventId").asText("");
            if (eventId.isBlank() || eventId.length() > 100) {
                throw new MalformedWebhookException("olay kimliği eksik");
            }
            return new WebhookEvent(eventId, EventType.valueOf(n.path("type").asText("")), UUID.fromString(n.path("shipmentId").asText("")),
                n.path("trackingNumber").asText(null));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new MalformedWebhookException("gövde okunamadı");
        }
    }

    // ---------- test ve geliştirme denetimi
    public void behaveNext(Behavior behavior) {
        this.next = behavior;
    }

    public synchronized void reset() {
        next = Behavior.NORMAL;
        shipments.clear();
        cancelled.clear();
    }

    public int shipmentCount() {
        return shipments.size();
    }

    public boolean wasCancelled(UUID shipmentId) {
        return cancelled.containsKey(shipmentId);
    }

    public Behavior nextBehavior() {
        return next;
    }

    public Delivery delivery(String eventId, EventType type, UUID shipmentId, String trackingNumber) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("type", type.name());
        payload.put("shipmentId", shipmentId.toString());
        payload.put("trackingNumber", trackingNumber);
        payload.put("occurredAt", Instant.now().toString());
        try {
            String body = mapper.writeValueAsString(payload);
            String timestamp = String.valueOf(Instant.now().getEpochSecond());
            return new Delivery(body, timestamp, sign(timestamp, body));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public String sign(String timestamp, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String label(String reference) {
        return "https://sandbox.cargo.invalid/label/" + reference; // .invalid: gerçek bir adres değildir
    }
}
