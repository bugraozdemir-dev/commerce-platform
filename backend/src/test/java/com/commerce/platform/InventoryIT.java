package com.commerce.platform;

import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.admin.domain.AdminRole;
import com.commerce.platform.admin.domain.AdminUser;
import com.commerce.platform.admin.domain.AdminUserRepository;
import com.commerce.platform.catalog.domain.Product;
import com.commerce.platform.catalog.domain.ProductRepository;
import com.commerce.platform.catalog.domain.ProductVariant;
import com.commerce.platform.catalog.domain.ProductVariantRepository;
import com.commerce.platform.inventory.application.StockService;
import com.commerce.platform.inventory.domain.StockAdjustmentReason;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.shared.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class InventoryIT {

    @Autowired MockMvc mvc;
    @Autowired StockService stock;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;
    @Autowired WarehouseRepository warehouses;

    AdminPrincipal admin;
    UUID variantId;
    UUID warehouseId;

    @BeforeEach
    void setUp() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        admin = AdminPrincipal.from(users.save(new AdminUser("inv-" + s + "@example.com",
            encoder.encode("not-used-password-1"), AdminRole.OWNER)));
        Product p = products.save(new Product("Stok Test " + s, "stok-test-" + s, null, null));
        variantId = variants.save(new ProductVariant(p.getId(), "INV-" + s, "Varyant", Map.of(), 1000, null,
            new BigDecimal("20"), null, null)).getId();
        warehouseId = warehouses.save(new Warehouse("W" + s.toUpperCase(), "Depo " + s, "İstanbul", null)).getId();
    }

    private int onHand() {
        return jdbc.queryForObject("select on_hand from inventory_items where variant_id = ? and warehouse_id = ?",
            Integer.class, variantId, warehouseId);
    }

    @Test
    void adjustUpAndDownWritesMovementsAndAudit() {
        stock.adjust(admin, variantId, warehouseId, 10, StockAdjustmentReason.INITIAL_STOCK, "ilk sayım");
        var result = stock.adjust(admin, variantId, warehouseId, -3, StockAdjustmentReason.DAMAGED, null);

        assertThat(result.onHand()).isEqualTo(7);
        assertThat(result.available()).isEqualTo(7);
        assertThat(onHand()).isEqualTo(7);
        Integer movements = jdbc.queryForObject("""
            select count(*) from stock_movements m join inventory_items i on i.id = m.inventory_item_id
             where i.variant_id = ? and i.warehouse_id = ?""", Integer.class, variantId, warehouseId);
        assertThat(movements).isEqualTo(2);
    }

    @Test
    void cannotGoBelowZero() {
        stock.adjust(admin, variantId, warehouseId, 2, StockAdjustmentReason.RECEIVED, null);
        assertThatThrownBy(() -> stock.adjust(admin, variantId, warehouseId, -3, StockAdjustmentReason.LOST, null))
            .isInstanceOf(ApiException.class)
            .extracting(e -> ((ApiException) e).code()).isEqualTo("INSUFFICIENT_STOCK");
        assertThat(onHand()).isEqualTo(2);
    }

    @Test
    void cannotDropBelowReserved() {
        stock.adjust(admin, variantId, warehouseId, 5, StockAdjustmentReason.RECEIVED, null);
        jdbc.update("update inventory_items set reserved = 4 where variant_id = ? and warehouse_id = ?", variantId, warehouseId);
        assertThatThrownBy(() -> stock.adjust(admin, variantId, warehouseId, -2, StockAdjustmentReason.CORRECTION, null))
            .isInstanceOf(ApiException.class);
        assertThat(onHand()).isEqualTo(5);
        // rezerve (4) üstünü düşmek serbest
        assertThat(stock.adjust(admin, variantId, warehouseId, -1, StockAdjustmentReason.CORRECTION, null).available()).isZero();
    }

    @Test
    void concurrentDecrementsNeverOversell() throws Exception {
        stock.adjust(admin, variantId, warehouseId, 5, StockAdjustmentReason.INITIAL_STOCK, null);

        int threads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    stock.adjust(admin, variantId, warehouseId, -1, StockAdjustmentReason.CORRECTION, null);
                    return true;
                } catch (ApiException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> f : futures) {
            if (f.get()) {
                succeeded++;
            }
        }
        pool.shutdown();

        assertThat(succeeded).isEqualTo(5);
        assertThat(onHand()).isZero();
    }

    @Test
    void databaseConstraintsRejectInvalidStockRows() {
        assertThatThrownBy(() -> jdbc.update(
            "insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, -1, 0)",
            UUID.randomUUID(), variantId, warehouseId)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
            "insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, 1, 2)",
            UUID.randomUUID(), variantId, warehouseId)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void adjustmentApiAndStockView() throws Exception {
        String body = "{\"variantId\":\"%s\",\"warehouseId\":\"%s\",\"delta\":8,\"reason\":\"RECEIVED\"}"
            .formatted(variantId, warehouseId);
        mvc.perform(post("/api/v1/admin/inventory/adjustments").with(user(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.onHand").value(8))
            .andExpect(jsonPath("$.available").value(8));

        mvc.perform(get("/api/v1/admin/inventory/stock").param("variantId", variantId.toString()).with(user(admin)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].onHand").value(8));

        String zero = "{\"variantId\":\"%s\",\"warehouseId\":\"%s\",\"delta\":0,\"reason\":\"CORRECTION\"}"
            .formatted(variantId, warehouseId);
        mvc.perform(post("/api/v1/admin/inventory/adjustments").with(user(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(zero))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("ZERO_DELTA"));
    }

    @Test
    void unknownWarehouseReturns404() throws Exception {
        String body = "{\"variantId\":\"%s\",\"warehouseId\":\"%s\",\"delta\":1,\"reason\":\"RECEIVED\"}"
            .formatted(variantId, UUID.randomUUID());
        mvc.perform(post("/api/v1/admin/inventory/adjustments").with(user(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isNotFound());
    }

    @Test
    void reasonMustMatchDirection() {
        assertThatThrownBy(() -> stock.adjust(admin, variantId, warehouseId, 5, StockAdjustmentReason.DAMAGED, null))
            .isInstanceOf(ApiException.class)
            .extracting(e -> ((ApiException) e).code()).isEqualTo("REASON_SIGN_MISMATCH");
        assertThatThrownBy(() -> stock.adjust(admin, variantId, warehouseId, -1, StockAdjustmentReason.RECEIVED, null))
            .isInstanceOf(ApiException.class);
    }
}
