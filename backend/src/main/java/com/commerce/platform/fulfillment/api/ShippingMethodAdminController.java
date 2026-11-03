package com.commerce.platform.fulfillment.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.fulfillment.application.ShippingMethodAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/shipping-methods")
@Tag(name = "Admin Shipping")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_ORDER_MANAGER')")
class ShippingMethodAdminController {

    private final ShippingMethodAdminService service;

    ShippingMethodAdminController(ShippingMethodAdminService service) {
        this.service = service;
    }

    @Operation(summary = "Kargo yöntemlerini listele (aktif/pasif)")
    @GetMapping
    List<ShippingMethodResponse> list() {
        return service.list();
    }

    @Operation(summary = "Kargo yöntemi oluştur. Kod çakışırsa 409 SHIPPING_CODE_TAKEN; en geç süre en erkenden küçükse 400 INVALID_DELIVERY_DAYS.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ShippingMethodResponse create(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody ShippingMethodRequest body) {
        return service.create(admin, body);
    }

    @Operation(summary = "Kargo yöntemini güncelle (kod değişmez; geçmiş siparişler etkilenmez)")
    @PutMapping("/{id}")
    ShippingMethodResponse update(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                                  @Valid @RequestBody ShippingMethodRequest body) {
        return service.update(admin, id, body);
    }
}
