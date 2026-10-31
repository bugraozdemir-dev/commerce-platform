package com.commerce.platform.inventory.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.VariantLookup;
import com.commerce.platform.inventory.domain.StockAdjustmentReason;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.shared.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Stok değişiklikleri tek atomik koşullu UPDATE ile yapılır (satır kilidi): eşzamanlı isteklerde
 * on_hand eksiye veya reserved altına düşemez. Her değişiklik stock_movements'a yazılır. (ADR-0009)
 */
@Service
public class StockService {

    private static final String UPSERT_ROW = """
        insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved)
        values (?, ?, ?, 0, 0)
        on conflict (variant_id, warehouse_id) do nothing
        """;

    private static final String ADJUST = """
        update inventory_items
           set on_hand = on_hand + ?, updated_at = now()
         where variant_id = ? and warehouse_id = ? and on_hand + ? >= reserved
        returning id, on_hand, reserved
        """;

    private static final String INSERT_MOVEMENT = """
        insert into stock_movements
            (id, inventory_item_id, movement_type, quantity_delta, on_hand_after, reason, note, admin_user_id)
        values (?, ?, 'ADJUSTMENT', ?, ?, ?, ?, ?)
        """;

    private final JdbcTemplate jdbc;
    private final WarehouseRepository warehouses;
    private final VariantLookup variants;
    private final AdminAuditService audit;

    StockService(JdbcTemplate jdbc, WarehouseRepository warehouses, VariantLookup variants, AdminAuditService audit) {
        this.jdbc = jdbc;
        this.warehouses = warehouses;
        this.variants = variants;
        this.audit = audit;
    }

    @Transactional
    public StockAdjustmentResult adjust(AdminPrincipal admin, UUID variantId, UUID warehouseId, int delta,
                                        StockAdjustmentReason reason, String note) {
        if (delta == 0) {
            throw ApiException.badRequest("ZERO_DELTA", "Miktar değişimi 0 olamaz.");
        }

        if (!reason.allows(delta)) {
            throw ApiException.badRequest("REASON_SIGN_MISMATCH",
                delta > 0 ? "Bu neden stok artışı için kullanılamaz." : "Bu neden stok düşüşü için kullanılamaz.");
        }

        Warehouse warehouse = warehouses.findById(warehouseId).orElseThrow(() -> ApiException.notFound("Depo"));
        if (!warehouse.isActive()) {
            throw ApiException.badRequest("WAREHOUSE_INACTIVE", "Pasif depoda stok işlemi yapılamaz.");
        }
        if (!variants.exists(variantId)) {
            throw ApiException.notFound("Varyant");
        }

        jdbc.update(UPSERT_ROW, UUID.randomUUID(), variantId, warehouseId);
        List<Row> rows = jdbc.query(ADJUST,
            (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getInt("on_hand"), rs.getInt("reserved")),
            delta, variantId, warehouseId, delta);
        if (rows.isEmpty()) {
            throw ApiException.conflict("INSUFFICIENT_STOCK",
                "Stok yetersiz: düşüş, rezerve edilmiş miktarın altına inemez.");
        }
        Row row = rows.get(0);

        jdbc.update(INSERT_MOVEMENT, UUID.randomUUID(), row.id(), delta, row.onHand(), reason.name(), note, admin.getId());
        audit.record(admin, "STOCK_ADJUSTED", "INVENTORY_ITEM", row.id().toString(),
            Map.of("variantId", variantId.toString(), "warehouseCode", warehouse.getCode(),
                "delta", delta, "reason", reason.name(), "onHandAfter", row.onHand()));
        return new StockAdjustmentResult(row.id(), row.onHand(), row.reserved(), row.onHand() - row.reserved());
    }

    @Transactional(readOnly = true)
    public List<StockLevel> levelsForVariant(UUID variantId) {
        if (!variants.exists(variantId)) {
            throw ApiException.notFound("Varyant");
        }
        return jdbc.query("""
            select w.id, w.code, w.name, i.on_hand, i.reserved
              from inventory_items i join warehouses w on w.id = i.warehouse_id
             where i.variant_id = ? order by w.code
            """,
            (rs, n) -> new StockLevel(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getInt("on_hand"), rs.getInt("reserved"), rs.getInt("on_hand") - rs.getInt("reserved")),
            variantId);
    }

    private record Row(UUID id, int onHand, int reserved) {}
}
