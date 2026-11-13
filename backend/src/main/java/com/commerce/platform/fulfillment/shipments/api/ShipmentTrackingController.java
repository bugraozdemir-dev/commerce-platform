package com.commerce.platform.fulfillment.shipments.api;

import com.commerce.platform.fulfillment.shipments.application.ShipmentTrackingService;
import com.commerce.platform.identity.CustomerPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@Tag(name = "Shipment Tracking")
class ShipmentTrackingController {

    private final ShipmentTrackingService tracking;

    ShipmentTrackingController(ShipmentTrackingService tracking) {
        this.tracking = tracking;
    }

    @Operation(summary = "Müşteri: siparişimin gönderileri (eskiden yeniye; yalnızca etiketi hazır/yolda/teslim edilenler). Başkasının/olmayan sipariş 404.")
    @GetMapping("/api/v1/me/orders/{number}/shipments")
    List<PublicShipmentView> mine(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable String number) {
        return tracking.forCustomer(me.getId(), number);
    }

    @Operation(summary = "Misafir (numara + erişim anahtarı): siparişin gönderileri. Eşleşmezse 404.")
    @PostMapping("/api/v1/orders/shipments")
    List<PublicShipmentView> guest(@Valid @RequestBody GuestRef ref) {
        return tracking.forGuest(ref.orderNumber(), ref.token());
    }
}
