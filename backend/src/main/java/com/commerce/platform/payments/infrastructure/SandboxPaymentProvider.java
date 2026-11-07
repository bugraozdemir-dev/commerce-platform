package com.commerce.platform.payments.infrastructure;

import com.commerce.platform.payments.domain.PaymentProvider;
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
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sahte (sandbox) sağlayıcı: GERÇEK PARA YOKTUR. Geliştirme ve testler içindir; durumu bellekte tutar (yeniden başlatınca kaybolur).
 * Webhook imzası: HMAC-SHA256 hex( secret, timestamp + "." + body ); başlıklar X-Sandbox-Timestamp ve X-Sandbox-Signature; zaman toleransı 5 dk.
 * Senaryo denetimi: behaveNext()/behaveNextRefund() bir sonraki oluşturma çağrısının davranışını belirler.
 */
@Component
@ConditionalOnProperty(name = "app.payments.provider", havingValue = "sandbox", matchIfMissing = true)
public class SandboxPaymentProvider implements PaymentProvider {

    public enum Behavior { NORMAL, REJECT, TIMEOUT_BEFORE_CREATE, TIMEOUT_AFTER_CREATE }

    public enum RefundBehavior { NORMAL, INSTANT, REJECT, TIMEOUT_BEFORE, TIMEOUT_AFTER }

    public record Delivery(String body, String timestamp, String signature) {
        public Map<String, String> headers() {
            return Map.of("x-sandbox-timestamp", timestamp, "x-sandbox-signature", signature);
        }
    }

    private record Stored(UUID paymentId, String reference, RemoteStatus status) {}

    private record StoredRefund(UUID refundId, String reference, RemoteStatus status) {}

    private static final long TOLERANCE_SECONDS = 300;

    private final ObjectMapper mapper;
    private final String secret;
    private final Map<UUID, Stored> byPayment = new ConcurrentHashMap<>();
    private final Map<String, UUID> byReference = new ConcurrentHashMap<>();
    private final Map<UUID, StoredRefund> refunds = new ConcurrentHashMap<>();
    private volatile Behavior next = Behavior.NORMAL;
    private volatile RefundBehavior nextRefund = RefundBehavior.NORMAL;

    SandboxPaymentProvider(ObjectMapper mapper, @Value("${app.payments.sandbox.webhook-secret}") String secret) {
        this.mapper = mapper;
        this.secret = secret;
    }

    @Override
    public String code() {
        return "sandbox";
    }

    @Override
    public synchronized CreateResult create(CreateRequest r) {
        Stored existing = byPayment.get(r.paymentId());
        if (existing != null) { // idempotent: aynı ödeme kimliği = aynı sağlayıcı ödemesi
            return new Created(existing.reference(), redirect(existing.reference()));
        }
        Behavior behavior = next;
        next = Behavior.NORMAL;
        switch (behavior) {
            case TIMEOUT_BEFORE_CREATE -> throw new ProviderUnavailableException("sandbox: zaman aşımı (istek ulaşmadı)");
            case REJECT -> {
                return new Rejected("CARD_NOT_SUPPORTED");
            }
            default -> { /* NORMAL ve TIMEOUT_AFTER_CREATE: ödeme oluşur */ }
        }
        String reference = "sbx_" + UUID.randomUUID().toString().replace("-", "");
        byPayment.put(r.paymentId(), new Stored(r.paymentId(), reference, RemoteStatus.PENDING));
        byReference.put(reference, r.paymentId());
        if (behavior == Behavior.TIMEOUT_AFTER_CREATE) {
            throw new ProviderUnavailableException("sandbox: zaman aşımı (ödeme oluştu, yanıt kayboldu)");
        }
        return new Created(reference, redirect(reference));
    }

    @Override
    public synchronized StatusResult status(UUID paymentId, String providerReference) {
        Stored s = paymentId == null ? null : byPayment.get(paymentId);
        if (s == null && providerReference != null) {
            UUID id = byReference.get(providerReference);
            s = id == null ? null : byPayment.get(id);
        }
        return new StatusResult(s == null ? RemoteStatus.UNKNOWN : s.status());
    }

    @Override
    public synchronized RefundResult refund(RefundRequest r) {
        StoredRefund existing = refunds.get(r.refundId());
        if (existing != null) { // idempotent
            return new RefundAccepted(existing.reference(), existing.status() == RemoteStatus.SUCCEEDED);
        }
        RefundBehavior behavior = nextRefund;
        nextRefund = RefundBehavior.NORMAL;
        switch (behavior) {
            case TIMEOUT_BEFORE -> throw new ProviderUnavailableException("sandbox: iade zaman aşımı (istek ulaşmadı)");
            case REJECT -> {
                return new RefundRejected("REFUND_NOT_ALLOWED");
            }
            default -> { /* NORMAL, INSTANT, TIMEOUT_AFTER: iade oluşur */ }
        }
        String reference = "sbr_" + UUID.randomUUID().toString().replace("-", "");
        RemoteStatus status = behavior == RefundBehavior.INSTANT ? RemoteStatus.SUCCEEDED : RemoteStatus.PENDING;
        refunds.put(r.refundId(), new StoredRefund(r.refundId(), reference, status));
        if (behavior == RefundBehavior.TIMEOUT_AFTER) {
            throw new ProviderUnavailableException("sandbox: iade zaman aşımı (iade oluştu, yanıt kayboldu)");
        }
        return new RefundAccepted(reference, status == RemoteStatus.SUCCEEDED);
    }

    @Override
    public synchronized StatusResult refundStatus(UUID refundId, String providerRefundReference) {
        StoredRefund s = refunds.get(refundId);
        return new StatusResult(s == null ? RemoteStatus.UNKNOWN : s.status());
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
        byte[] expected = sign(timestamp, rawBody).getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, signature.toLowerCase().getBytes(StandardCharsets.UTF_8))) { // sabit zamanlı karşılaştırma
            throw new InvalidSignatureException("imza uyuşmuyor");
        }
        try {
            JsonNode n = mapper.readTree(rawBody);
            String eventId = n.path("eventId").asText("");
            if (eventId.isBlank() || eventId.length() > 100 || !n.hasNonNull("amountMinor") || !n.hasNonNull("currency")) {
                throw new MalformedWebhookException("zorunlu alan eksik");
            }
            UUID refundId = n.hasNonNull("refundId") ? UUID.fromString(n.get("refundId").asText()) : null;
            return new WebhookEvent(eventId, EventType.valueOf(n.path("type").asText("")), UUID.fromString(n.path("paymentId").asText("")),
                refundId, n.path("providerReference").asText(null), n.get("amountMinor").asLong(), n.get("currency").asText());
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new MalformedWebhookException("gövde okunamadı");
        }
    }

    // ---------- test ve geliştirme denetimi
    public void behaveNext(Behavior behavior) {
        this.next = behavior;
    }

    public void behaveNextRefund(RefundBehavior behavior) {
        this.nextRefund = behavior;
    }

    public Behavior nextBehavior() {
        return next;
    }

    public RefundBehavior nextRefundBehavior() {
        return nextRefund;
    }

    public synchronized void reset() {
        next = Behavior.NORMAL;
        nextRefund = RefundBehavior.NORMAL;
        byPayment.clear();
        byReference.clear();
        refunds.clear();
    }

    public int paymentCount() {
        return byPayment.size();
    }

    public int refundCount() {
        return refunds.size();
    }

    public Optional<String> referenceOf(UUID paymentId) {
        return Optional.ofNullable(byPayment.get(paymentId)).map(Stored::reference);
    }

    public Optional<String> refundReferenceOf(UUID refundId) {
        return Optional.ofNullable(refunds.get(refundId)).map(StoredRefund::reference);
    }

    public synchronized void setStatus(UUID paymentId, RemoteStatus status) {
        Stored s = byPayment.get(paymentId);
        if (s != null) {
            byPayment.put(paymentId, new Stored(s.paymentId(), s.reference(), status));
        }
    }

    public synchronized void setRefundStatus(UUID refundId, RemoteStatus status) {
        StoredRefund s = refunds.get(refundId);
        if (s != null) {
            refunds.put(refundId, new StoredRefund(s.refundId(), s.reference(), status));
        }
    }

    /** Geçerli imzalı bir ödeme webhook teslimatı üretir (tek bir gerçek sağlayıcının yapacağı gibi). */
    public Delivery delivery(String eventId, EventType type, UUID paymentId, String reference, long amountMinor, String currency) {
        return build(eventId, type, paymentId, null, reference, amountMinor, currency);
    }

    /** Geçerli imzalı bir iade webhook teslimatı (REFUND_SUCCEEDED / REFUND_FAILED). */
    public Delivery refundDelivery(String eventId, EventType type, UUID paymentId, UUID refundId, String reference, long amountMinor, String currency) {
        return build(eventId, type, paymentId, refundId, reference, amountMinor, currency);
    }

    private Delivery build(String eventId, EventType type, UUID paymentId, UUID refundId, String reference, long amountMinor, String currency) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("type", type.name());
        payload.put("paymentId", paymentId.toString());
        if (refundId != null) {
            payload.put("refundId", refundId.toString());
        }
        payload.put("providerReference", reference);
        payload.put("amountMinor", amountMinor);
        payload.put("currency", currency);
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

    private static String redirect(String reference) {
        return "https://sandbox.pay.invalid/checkout/" + reference; // .invalid: gerçek bir adres değildir
    }
}
