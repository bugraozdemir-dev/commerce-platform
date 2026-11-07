package com.commerce.platform.orders.api;

import com.commerce.platform.orders.application.AdminOrderService;
import com.commerce.platform.shared.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/orders")
@Tag(name = "Admin Orders")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_ORDER_MANAGER','ADMIN_SUPPORT')")
class AdminOrderController {

    private final AdminOrderService orders;

    AdminOrderController(AdminOrderService orders) {
        this.orders = orders;
    }

    @Operation(summary = "Siparişler (yeni önce): status (boş = hepsi), q (sipariş no ya da e-posta içinde arar), page 0'dan, size en çok 100. 400 INVALID_STATUS.")
    @GetMapping
    PageResponse<AdminOrderSummary> list(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return orders.list(status, q, page, size);
    }

    @Operation(summary = "Sipariş detayı: kalemler (iade için kimlikleriyle), kargo, toplamlar, indirimler, durum geçmişi, mesafeli satış onayı. Olmayan/bozuk numara 404.")
    @GetMapping("/{number}")
    AdminOrderDetail detail(@PathVariable String number) {
        return orders.detail(number);
    }
}
