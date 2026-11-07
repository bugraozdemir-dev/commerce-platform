package com.commerce.platform.inventory;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.inventory.application.StockService;
import com.commerce.platform.inventory.domain.StockAdjustmentReason;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** İade edilen ürünün satılabilir stoğa alınması. Otomatik DEĞİL: yalnızca yönetici işlemiyle (ADR-0022). Çağıranın işlemine katılır. */
@Service
public class ReturnedStock {

    private final StockService stock;

    ReturnedStock(StockService stock) {
        this.stock = stock;
    }

    public void add(AdminPrincipal admin, UUID variantId, UUID warehouseId, int quantity, String note) {
        stock.adjust(admin, variantId, warehouseId, quantity, StockAdjustmentReason.RETURNED, note);
    }
}
