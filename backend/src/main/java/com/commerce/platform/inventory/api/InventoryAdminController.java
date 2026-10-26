package com.commerce.platform.inventory.api;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.inventory.application.StockAdjustmentResult;
import com.commerce.platform.inventory.application.StockLevel;
import com.commerce.platform.inventory.application.StockService;
import com.commerce.platform.inventory.application.WarehouseAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/inventory")
@Tag(name = "Admin Inventory")
@PreAuthorize("hasAnyRole('ADMIN_OWNER','ADMIN_CATALOG_MANAGER')")
class InventoryAdminController {

    private final WarehouseAdminService warehouses;
    private final StockService stock;

    InventoryAdminController(WarehouseAdminService warehouses, StockService stock) {
        this.warehouses = warehouses;
        this.stock = stock;
    }

    @Operation(summary = "Depo oluştur. Kod çakışırsa 409; kod sonradan değişmez.")
    @PostMapping("/warehouses")
    @ResponseStatus(HttpStatus.CREATED)
    WarehouseResponse createWarehouse(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody WarehouseRequest body) {
        return warehouses.create(admin, body);
    }

    @Operation(summary = "Depoları listele")
    @GetMapping("/warehouses")
    List<WarehouseResponse> listWarehouses() {
        return warehouses.list();
    }

    @Operation(summary = "Depo güncelle (ad, şehir, adres, aktiflik)")
    @PutMapping("/warehouses/{id}")
    WarehouseResponse updateWarehouse(@AuthenticationPrincipal AdminPrincipal admin, @PathVariable UUID id,
                                      @Valid @RequestBody WarehouseRequest body) {
        return warehouses.update(admin, id, body);
    }

    @Operation(summary = "Stok düzeltme (+/-). Rezerve miktarın altına inen düşüş 409 INSUFFICIENT_STOCK.")
    @PostMapping("/adjustments")
    StockAdjustmentResult adjust(@AuthenticationPrincipal AdminPrincipal admin, @Valid @RequestBody StockAdjustmentRequest body) {
        return stock.adjust(admin, body.variantId(), body.warehouseId(), body.delta(), body.reason(), body.note());
    }

    @Operation(summary = "Bir varyantın depo bazlı stok durumu (on_hand, reserved, available)")
    @GetMapping("/stock")
    List<StockLevel> stock(@RequestParam UUID variantId) {
        return stock.levelsForVariant(variantId);
    }
}
