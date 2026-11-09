package com.commerce.platform.fulfillment.shipments.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.fulfillment.shipments.application.ShipmentService;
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
@Tag(name = "Admin Shipments")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_ORDER_MANAGER')")
class ShipmentController {

    private final ShipmentService shipments;

    ShipmentController(ShipmentService shipments) {
        this.shipments = shipments;
    }

    @Operation(summary = "Gönderi oluştur (kalem + adet). Idempotency-Key ZORUNLU; aynı anahtarla tekrar aynı gönderiyi döner. 201 yeni, 200 tekrar, 202 sağlayıcıdan yanıt alınamadı "
        + "(REQUESTED; aynı anahtarla tekrar deneyin). Sipariş PROCESSING olur, stok kargo teslim alınana kadar rezerve kalır. "
        + "409: ORDER_NOT_SHIPPABLE, SHIPMENT_IN_PROGRESS, SHIPMENT_QUANTITY_EXCEEDED; 400: SHIPMENT_LINE_UNKNOWN, DUPLICATE_SHIPMENT_LINE.")
    @PostMapping("/api/v1/admin/orders/{number}/shipments")
    ResponseEntity<ShipmentView> create(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable String number,
                                        @Valid @RequestBody CreateShipmentRequest body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        ShipmentService.Initiated result = shipments.create(admin, number,
            body.lines().stream().map(l -> new ShipmentService.Line(l.orderItemId(), l.quantity())).toList(), key);
        HttpStatus status = result.uncertain() ? HttpStatus.ACCEPTED : result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.shipment());
    }

    @Operation(summary = "Siparişin gönderileri (yeni önce)")
    @GetMapping("/api/v1/admin/orders/{number}/shipments")
    List<ShipmentView> list(@PathVariable String number) {
        return shipments.listForOrder(number);
    }

    @Operation(summary = "Gönderilebilir miktarlar: kalem başına sipariş, iade, aktif gönderi ve kalan adet; canCreate/blockedReason. Gönderi oluşturma doğrulaması aynı hesabı kullanır.")
    @GetMapping("/api/v1/admin/orders/{number}/shippable")
    ShippableView shippable(@PathVariable String number) {
        return shipments.shippable(number);
    }

    @Operation(summary = "Gönderiyi iptal et (yalnızca kargoya teslim edilmemiş). Tekrarı idempotent. Başka gönderi kalmazsa sipariş CONFIRMED'a döner. 409 SHIPMENT_NOT_CANCELLABLE.")
    @PostMapping("/api/v1/admin/shipments/{id}/cancel")
    ShipmentView cancel(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id) {
        return shipments.cancel(admin, id);
    }
}
