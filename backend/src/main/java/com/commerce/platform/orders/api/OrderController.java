package com.commerce.platform.orders.api;

import com.commerce.platform.identity.CustomerPrincipal;
import com.commerce.platform.orders.OrderView;
import com.commerce.platform.orders.application.OrderService;
import com.commerce.platform.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Orders")
class OrderController {

    private final OrderService orders;

    OrderController(OrderService orders) {
        this.orders = orders;
    }

    @Operation(summary = "Siparişlerim (yeni önce). page 0'dan, size en çok 50.")
    @GetMapping("/api/v1/me/orders")
    PageResponse<OrderSummary> list(@AuthenticationPrincipal CustomerPrincipal me,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return orders.list(me.getId(), page, size);
    }

    @Operation(summary = "Sipariş detayı. Başkasının/olmayan sipariş 404.")
    @GetMapping("/api/v1/me/orders/{number}")
    OrderView detail(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable String number) {
        return orders.getForCustomer(me.getId(), number);
    }

    @Operation(summary = "Siparişi iptal et (yalnızca ödeme bekleyen, ödemesi başlamamış). Tekrarı idempotent. 409: ORDER_NOT_CANCELLABLE, PAYMENT_IN_PROGRESS.")
    @PostMapping("/api/v1/me/orders/{number}/cancel")
    OrderView cancel(@AuthenticationPrincipal CustomerPrincipal me, @PathVariable String number) {
        return orders.cancelForCustomer(me.getId(), number);
    }

    @Operation(summary = "Misafir sipariş sorgulama: sipariş numarası + e-postadaki erişim anahtarı. Eşleşmezse hep 404.")
    @PostMapping("/api/v1/orders/lookup")
    OrderView lookup(@Valid @RequestBody OrderLookupRequest body) {
        return orders.lookupGuest(body.orderNumber(), body.token());
    }

    @Operation(summary = "Misafir sipariş iptali (numara + anahtar). Koşullar müşteri iptaliyle aynı.")
    @PostMapping("/api/v1/orders/cancel")
    OrderView cancelAsGuest(@Valid @RequestBody OrderLookupRequest body) {
        return orders.cancelForGuest(body.orderNumber(), body.token());
    }
}
