package com.commerce.platform.payments.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.payments.application.RefundCalculator;
import com.commerce.platform.payments.application.RefundService;
import com.commerce.platform.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Admin Payments & Refunds")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_ORDER_MANAGER')")
class AdminPaymentController {

    private static final String RESULT_DOC = " Idempotency-Key başlığı ZORUNLU (aynı anahtarla tekrar aynı iadeyi döner). 201 yeni iade, 200 tekrar, 202 sağlayıcıdan yanıt alınamadı "
        + "(iade INITIATED; aynı anahtarla tekrar deneyin).";

    private final RefundService refunds;

    AdminPaymentController(RefundService refunds) {
        this.refunds = refunds;
    }

    @Operation(summary = "Kalem iadesi (ve isteğe bağlı kargo iadesi); tutar sipariş anlık görüntüsünden hesaplanır." + RESULT_DOC
        + " 409: ORDER_NOT_PAID, NO_REFUNDABLE_PAYMENT, REFUND_IN_PROGRESS, REFUND_QUANTITY_EXCEEDED, SHIPPING_ALREADY_REFUNDED, NO_SHIPPING_FEE, NOTHING_TO_REFUND, REFUND_EXCEEDS_PAYMENT.")
    @PostMapping("/api/v1/admin/orders/{number}/refunds")
    ResponseEntity<RefundView> refund(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable String number,
                                      @Valid @RequestBody RefundItemsRequest body,
                                      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        List<RefundCalculator.Request> lines = body.lines() == null ? List.of()
            : body.lines().stream().map(l -> new RefundCalculator.Request(l.orderItemId(), l.quantity())).toList();
        return respond(refunds.refundItems(admin, number, lines, body.includeShipping(), body.reason(), body.note(), key));
    }

    @Operation(summary = "Siparişin iade kayıtları (yeni önce)")
    @GetMapping("/api/v1/admin/orders/{number}/refunds")
    List<RefundView> list(@PathVariable String number) {
        return refunds.listForOrder(number);
    }

    @Operation(summary = "Ödemesi alınmış (CONFIRMED, kargolanmamış) siparişi iptal et ve kalan tutarın tamamını iade et; stok serbest kalır." + RESULT_DOC
        + " 409: ORDER_NOT_CANCELLABLE, NO_REFUNDABLE_PAYMENT, REFUND_IN_PROGRESS.")
    @PostMapping("/api/v1/admin/orders/{number}/cancel-and-refund")
    ResponseEntity<CancelAndRefundView> cancelAndRefund(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable String number,
                                                        @Valid @RequestBody(required = false) CancelAndRefundRequest body,
                                                        @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        RefundService.CancelResult result = refunds.cancelAndRefund(admin, number, body == null ? null : body.note(), key);
        RefundService.Initiated initiated = result.refund();
        HttpStatus status = initiated == null ? HttpStatus.OK : initiated.uncertain() ? HttpStatus.ACCEPTED
            : initiated.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(new CancelAndRefundView(result.orderStatus(), initiated == null ? null : initiated.refund()));
    }

    @Operation(summary = "İncelemedeki (mükerrer / iptal siparişe gelen) ödemenin kalan tutarını iade et." + RESULT_DOC
        + " 409: REMAINDER_REFUND_NOT_ALLOWED, PAYMENT_NOT_REFUNDABLE, REFUND_IN_PROGRESS, NOTHING_TO_REFUND.")
    @PostMapping("/api/v1/admin/payments/{id}/refund-remainder")
    ResponseEntity<RefundView> refundRemainder(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                                               @Valid @RequestBody RemainderRequest body,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return respond(refunds.refundRemainder(admin, id, body.reason(), body.note(), key));
    }

    @Operation(summary = "İnceleme gerektiren ödemeler (yeni önce). Para hareketi otomatik yapılmaz; yönetici karar verir.")
    @GetMapping("/api/v1/admin/payments/review")
    PageResponse<ReviewPaymentView> review(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return refunds.reviewQueue(page, size);
    }

    @Operation(summary = "İncelemeyi notla kapat (karar: iade gerekmiyor/yapıldı). Zaten kapalıysa 409 NOT_UNDER_REVIEW.")
    @PostMapping("/api/v1/admin/payments/{id}/resolve-review")
    ResponseEntity<Void> resolveReview(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                                       @Valid @RequestBody ResolveReviewRequest body) {
        refunds.resolveReview(admin, id, body.note());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Tamamlanmış iadedeki ürünleri seçilen depoda stoğa al (otomatik DEĞİL). İade edilen adedi aşamaz: 409 RESTOCK_NOT_ALLOWED; iade tamamlanmadıysa 409 REFUND_NOT_COMPLETED.")
    @PostMapping("/api/v1/admin/refunds/{id}/restock")
    RefundView restock(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id, @Valid @RequestBody RestockRequest body) {
        return refunds.restock(admin, id, body.lines().stream()
            .map(l -> new RefundService.RestockLine(l.orderItemId(), l.warehouseId(), l.quantity())).toList());
    }

    @Operation(summary = "Siparişin ödeme denemeleri (yeni önce): durum, iade tutarları, inceleme bilgisi")
    @GetMapping("/api/v1/admin/orders/{number}/payments")
    List<AdminPaymentView> paymentsOf(@PathVariable String number) {
        return refunds.paymentsForOrder(number);
    }

    private static ResponseEntity<RefundView> respond(RefundService.Initiated result) {
        HttpStatus status = result.uncertain() ? HttpStatus.ACCEPTED : result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.refund());
    }
}
