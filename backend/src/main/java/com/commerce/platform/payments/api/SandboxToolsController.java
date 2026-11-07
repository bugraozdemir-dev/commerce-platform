package com.commerce.platform.payments.api;

import com.commerce.platform.payments.application.SandboxToolsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** YALNIZCA SANDBOX: gerçek sağlayıcıda bu uçlar yoktur (ADR-0024). Yalnızca Sahip. */
@RestController
@RequestMapping("/api/v1/admin/sandbox")
@Tag(name = "Admin Sandbox")
@PreAuthorize("hasRole('ADMIN_OWNER')")
@Validated
@ConditionalOnProperty(name = "app.payments.provider", havingValue = "sandbox", matchIfMissing = true)
class SandboxToolsController {

    private final SandboxToolsService tools;

    SandboxToolsController(SandboxToolsService tools) {
        this.tools = tools;
    }

    @Operation(summary = "Sandbox durumu: sıradaki davranışlar ve son 20 ödeme/iade")
    @GetMapping("/overview")
    SandboxDtos.Overview overview() {
        return tools.overview();
    }

    @Operation(summary = "Sıradaki ödeme/iade OLUŞTURMA çağrısının davranışını belirle (yalnızca bir çağrı için geçerli)")
    @PutMapping("/behavior")
    ResponseEntity<Void> behavior(@RequestBody SandboxDtos.BehaviorRequest body) {
        tools.setBehavior(body);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Ödeme için imzalı webhook olayı gönder (gerçek webhook yolundan geçer). 400 INVALID_EVENT_TYPE.")
    @PostMapping("/payments/{id}/events")
    SandboxDtos.EventResult paymentEvent(@PathVariable UUID id, @Valid @RequestBody SandboxDtos.EventRequest body) {
        return tools.sendPaymentEvent(id, body.type(), body.eventId(), body.amountMinor());
    }

    @Operation(summary = "İade için imzalı webhook olayı gönder (REFUND_SUCCEEDED / REFUND_FAILED)")
    @PostMapping("/refunds/{id}/events")
    SandboxDtos.EventResult refundEvent(@PathVariable UUID id, @Valid @RequestBody SandboxDtos.EventRequest body) {
        return tools.sendRefundEvent(id, body.type(), body.eventId(), body.amountMinor());
    }

    @Operation(summary = "Sandbox'ın 'uzaktaki' ödeme durumunu değiştir (uzlaştırma denemesi için; webhook göndermez)")
    @PostMapping("/payments/{id}/remote-status")
    ResponseEntity<Void> paymentRemoteStatus(@PathVariable UUID id, @Valid @RequestBody SandboxDtos.StatusRequest body) {
        tools.setPaymentRemoteStatus(id, body.status());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Sandbox'ın 'uzaktaki' iade durumunu değiştir")
    @PostMapping("/refunds/{id}/remote-status")
    ResponseEntity<Void> refundRemoteStatus(@PathVariable UUID id, @Valid @RequestBody SandboxDtos.StatusRequest body) {
        tools.setRefundRemoteStatus(id, body.status());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Ödemeyi 1 saat yaşlandır (uzlaştırma 10 dakikadan eski kayıtlara bakar)")
    @PostMapping("/payments/{id}/age")
    ResponseEntity<Void> agePayment(@PathVariable UUID id) {
        tools.agePayment(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "İadeyi 1 saat yaşlandır")
    @PostMapping("/refunds/{id}/age")
    ResponseEntity<Void> ageRefund(@PathVariable UUID id) {
        tools.ageRefund(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Ödeme bekleyen siparişin ödeme penceresini kapat (sonra 'süresi dolanları işle' ile iptal edilir). 409 NOT_APPLICABLE.")
    @PostMapping("/orders/{number}/expire-window")
    ResponseEntity<Void> expireWindow(@PathVariable @Size(max = 40) String number) {
        tools.expireOrderWindow(number);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Uzlaştırmayı hemen çalıştır: {payments, refunds} sayıları")
    @PostMapping("/jobs/reconcile")
    Map<String, Integer> reconcile() {
        return tools.reconcile();
    }

    @Operation(summary = "Süresi dolan siparişleri ve rezervasyonları hemen işle: {ordersCancelled, reservationsExpired}")
    @PostMapping("/jobs/expire")
    Map<String, Integer> expire() {
        return tools.expire();
    }
}
