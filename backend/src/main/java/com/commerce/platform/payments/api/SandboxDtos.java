package com.commerce.platform.payments.api;

import com.commerce.platform.payments.domain.PaymentProvider;
import com.commerce.platform.payments.infrastructure.SandboxPaymentProvider;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Sandbox araçlarının istek/yanıt tipleri. */
public final class SandboxDtos {

    private SandboxDtos() {}

    /** Alanlar isteğe bağlıdır; verilen davranış yalnızca bir SONRAKİ oluşturma çağrısı için geçerlidir. */
    public record BehaviorRequest(SandboxPaymentProvider.Behavior payment, SandboxPaymentProvider.RefundBehavior refund) {}

    /** eventId verilmezse üretilir; aynı kimlikle tekrar gönderme "DUPLICATE" davranışını sınar. amountMinor kayıttaki tutarı geçersiz kılar (uyuşmazlık denemesi). */
    public record EventRequest(@NotNull PaymentProvider.EventType type, @Size(max = 100) String eventId, @Min(1) Long amountMinor) {}

    public record StatusRequest(@NotNull PaymentProvider.RemoteStatus status) {}

    public record EventResult(String eventId, String result) {}

    public record PaymentRow(UUID id, String orderNumber, String status, long amountMinor, long refundedMinor, long refundPendingMinor,
                             boolean needsReview, Instant createdAt) {}

    public record RefundRow(UUID id, UUID paymentId, String orderNumber, String status, long amountMinor, Instant createdAt) {}

    public record Overview(String paymentBehavior, String refundBehavior, int paymentCount, int refundCount,
                           List<PaymentRow> payments, List<RefundRow> refunds) {}
}
