package com.commerce.platform;

import com.commerce.platform.catalog.domain.Product;
import com.commerce.platform.catalog.domain.ProductRepository;
import com.commerce.platform.catalog.domain.ProductVariant;
import com.commerce.platform.catalog.domain.ProductVariantRepository;
import com.commerce.platform.inventory.StockReservations;
import com.commerce.platform.inventory.StockReservations.Line;
import com.commerce.platform.inventory.StockReservations.Reservation;
import com.commerce.platform.inventory.domain.Warehouse;
import com.commerce.platform.inventory.domain.WarehouseRepository;
import com.commerce.platform.shared.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfig.class)
class StockReservationIT {

    private static final Duration TTL = Duration.ofMinutes(30);

    @Autowired StockReservations reservations;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProductRepository products;
    @Autowired ProductVariantRepository variants;
    @Autowired WarehouseRepository warehouses;

    // ---------- yardımcılar
    private UUID variant() {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Product p = products.save(new Product("Rez Ürünü " + s, "rez-" + s, null, null));
        return variants.save(new ProductVariant(p.getId(), "RZ-" + s, "Varyant " + s, Map.of(), 1000, null,
            new BigDecimal("20"), null, null)).getId();
    }

    private String sku(UUID variantId) {
        return jdbc.queryForObject("select sku from product_variants where id = ?", String.class, variantId);
    }

    private UUID warehouse(boolean active) {
        String s = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        UUID id = warehouses.save(new Warehouse("R" + s, "Depo " + s, "İstanbul", null)).getId();
        if (!active) {
            jdbc.update("update warehouses set is_active = false where id = ?", id);
        }
        return id;
    }

    private void stock(UUID variantId, UUID warehouseId, int onHand) {
        jdbc.update("insert into inventory_items (id, variant_id, warehouse_id, on_hand, reserved) values (?, ?, ?, ?, 0)",
            UUID.randomUUID(), variantId, warehouseId, onHand);
    }

    private int reserved(UUID variantId) {
        return jdbc.queryForObject("select coalesce(sum(reserved), 0) from inventory_items where variant_id = ?", Integer.class, variantId);
    }

    private int openReservationTotal(UUID variantId) {
        return jdbc.queryForObject("""
            select coalesce(sum(r.quantity), 0) from stock_reservations r join inventory_items i on i.id = r.inventory_item_id
             where i.variant_id = ? and r.status in ('ACTIVE','COMMITTED')""", Integer.class, variantId);
    }

    private String statuses(UUID reference) {
        return jdbc.queryForObject("select string_agg(status, ',' order by status) from stock_reservations where reference_id = ?",
            String.class, reference);
    }

    private Reservation reserve(UUID reference, UUID variantId, int qty) {
        return reservations.reserve(reference, List.of(new Line(variantId, qty)), TTL);
    }

    private static String codeOf(Throwable t) {
        return ((ApiException) t).code();
    }

    // ---------- temel akış
    @Test
    void reserveHoldsStockKeepsTheOrderInOneWarehouseAndSetsAnExpiry() {
        UUID v1 = variant();
        UUID v2 = variant();
        UUID w1 = warehouse(true);
        UUID w2 = warehouse(true);
        stock(v1, w1, 10); stock(v2, w1, 10); stock(v1, w2, 100); stock(v2, w2, 100);

        UUID ref = UUID.randomUUID();
        Reservation r = reservations.reserve(ref, List.of(new Line(v1, 3), new Line(v2, 2)), TTL);

        assertThat(r.allocations()).hasSize(2);
        assertThat(r.allocations().stream().map(StockReservations.Allocation::warehouseId).distinct()).hasSize(1);
        assertThat(r.split()).isFalse();
        assertThat(r.expiresAt()).isAfter(java.time.Instant.now().plus(Duration.ofMinutes(29)));
        assertThat(reserved(v1)).isEqualTo(3);
        assertThat(reserved(v2)).isEqualTo(2);
        assertThat(statuses(ref)).isEqualTo("ACTIVE,ACTIVE");
    }

    @Test
    void splitsAcrossWarehousesWhenNoSingleOneCoversTheOrder() {
        UUID v1 = variant();
        UUID v2 = variant();
        UUID w1 = warehouse(true);
        UUID w2 = warehouse(true);
        stock(v1, w1, 5);
        stock(v2, w2, 5);

        Reservation r = reservations.reserve(UUID.randomUUID(), List.of(new Line(v1, 2), new Line(v2, 2)), TTL);
        assertThat(r.split()).isTrue();
        assertThat(r.allocations().stream().map(StockReservations.Allocation::warehouseId).distinct()).hasSize(2);
    }

    @Test
    void reserveIsIdempotentPerReferenceAndRejectsDifferentLines() {
        UUID v = variant();
        UUID w = warehouse(true);
        stock(v, w, 10);
        UUID ref = UUID.randomUUID();

        reserve(ref, v, 3);
        reserve(ref, v, 3);
        assertThat(reserved(v)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from stock_reservations where reference_id = ?", Integer.class, ref)).isEqualTo(1);

        assertThatThrownBy(() -> reserve(ref, v, 4)).isInstanceOf(ApiException.class).extracting(e -> codeOf(e)).isEqualTo("RESERVATION_MISMATCH");
        assertThat(reserved(v)).isEqualTo(3);
    }

    @Test
    void insufficientStockChangesNothingAndNamesTheShortSku() {
        UUID v1 = variant();
        UUID v2 = variant();
        UUID w = warehouse(true);
        stock(v1, w, 5);
        stock(v2, w, 1);
        UUID ref = UUID.randomUUID();

        assertThatThrownBy(() -> reservations.reserve(ref, List.of(new Line(v1, 2), new Line(v2, 2)), TTL))
            .isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(e.code()).isEqualTo("INSUFFICIENT_STOCK");
                assertThat(e.details()).containsOnlyKeys(sku(v2));
                assertThat(e.details().get(sku(v2))).contains("1");
            });
        assertThat(reserved(v1)).isZero();
        assertThat(reserved(v2)).isZero();
        assertThat(statuses(ref)).isNull();
    }

    @Test
    void inactiveWarehousesAreNeverUsed() {
        UUID v = variant();
        UUID active = warehouse(true);
        UUID inactive = warehouse(false);
        stock(v, active, 2);
        stock(v, inactive, 100);

        assertThatThrownBy(() -> reserve(UUID.randomUUID(), v, 5)).isInstanceOf(ApiException.class)
            .extracting(e -> codeOf(e)).isEqualTo("INSUFFICIENT_STOCK");
        Reservation r = reserve(UUID.randomUUID(), v, 2);
        assertThat(r.allocations().get(0).warehouseId()).isEqualTo(active);
    }

    // ---------- yaşam döngüsü
    @Test
    void releaseFreesStockIsIdempotentAndCannotBeCommittedAfterwards() {
        UUID v = variant();
        UUID w = warehouse(true);
        stock(v, w, 10);
        UUID ref = UUID.randomUUID();
        reserve(ref, v, 4);

        assertThat(reservations.release(ref)).isEqualTo(1);
        assertThat(reserved(v)).isZero();
        assertThat(statuses(ref)).isEqualTo("RELEASED");
        assertThat(reservations.release(ref)).isZero();
        assertThat(reserved(v)).isZero();
        assertThatThrownBy(() -> reservations.commit(ref)).isInstanceOf(ApiException.class)
            .extracting(e -> codeOf(e)).isEqualTo("RESERVATION_NOT_ACTIVE");
        assertThatThrownBy(() -> reservations.commit(UUID.randomUUID())).isInstanceOf(ApiException.class)
            .extracting(e -> codeOf(e)).isEqualTo("NOT_FOUND");
    }

    @Test
    void commitKeepsTheStockHeldIsIdempotentAndCanStillBeReleasedBeforeShipping() {
        UUID v = variant();
        UUID w = warehouse(true);
        stock(v, w, 10);
        UUID ref = UUID.randomUUID();
        reserve(ref, v, 4);

        reservations.commit(ref);
        reservations.commit(ref);
        assertThat(statuses(ref)).isEqualTo("COMMITTED");
        assertThat(reserved(v)).isEqualTo(4); // ayrılı kalır
        assertThat(jdbc.queryForObject("select expires_at is null from stock_reservations where reference_id = ?", Boolean.class, ref)).isTrue();

        reservations.release(ref); // sevk öncesi iptal
        assertThat(reserved(v)).isZero();
        assertThat(statuses(ref)).isEqualTo("RELEASED");
    }

    @Test
    void expiryReleasesOnlyDueReservationsAndRespectsTheHold() {
        UUID v = variant();
        UUID w = warehouse(true);
        stock(v, w, 20);
        UUID due = UUID.randomUUID();
        UUID held = UUID.randomUUID();
        UUID fresh = UUID.randomUUID();
        reserve(due, v, 2);
        reserve(held, v, 3);
        reserve(fresh, v, 1);
        jdbc.update("update stock_reservations set expires_at = now() - interval '1 minute' where reference_id in (?, ?)", due, held);
        reservations.hold(held); // belirsiz ödeme: süre dolumu dokunmaz

        assertThat(reservations.expireDue()).isGreaterThanOrEqualTo(1);

        assertThat(statuses(due)).isEqualTo("EXPIRED");
        assertThat(statuses(held)).isEqualTo("ACTIVE");
        assertThat(statuses(fresh)).isEqualTo("ACTIVE");
        assertThat(reserved(v)).isEqualTo(4); // 3 (bekleyen) + 1 (taze)

        // Geç gelen ödeme: süresi dolmuş rezervasyon onaylanamaz.
        assertThatThrownBy(() -> reservations.commit(due)).isInstanceOf(ApiException.class)
            .extracting(e -> codeOf(e)).isEqualTo("RESERVATION_NOT_ACTIVE");

        // Uzlaşma: bekleyen rezervasyon artık onaylanabilir ya da bırakılabilir.
        reservations.commit(held);
        assertThat(statuses(held)).isEqualTo("COMMITTED");
        assertThat(reservations.release(fresh)).isEqualTo(1);
        assertThat(reserved(v)).isEqualTo(3);
    }

    // ---------- eşzamanlılık (gerçek PostgreSQL)
    @Test
    void theLastItemIsReservedByExactlyOneOfTwoConcurrentCustomers() throws Exception {
        UUID v = variant();
        UUID w = warehouse(true);
        stock(v, w, 1);
        assertThat(runConcurrently(2, v)).isEqualTo(1);
        assertThat(reserved(v)).isEqualTo(1);
    }

    @Test
    void concurrentReservationsNeverOversellAndReservedMatchesOpenReservations() throws Exception {
        UUID v = variant();
        UUID w1 = warehouse(true);
        UUID w2 = warehouse(true);
        stock(v, w1, 3);
        stock(v, w2, 2); // toplam 5, iki depoya bölünmüş

        assertThat(runConcurrently(12, v)).isEqualTo(5);
        assertThat(reserved(v)).isEqualTo(5);
        assertThat(openReservationTotal(v)).isEqualTo(5);
        assertThat(jdbc.queryForObject("select count(*) from inventory_items where variant_id = ? and reserved > on_hand",
            Integer.class, v)).isZero();
    }

    @Test
    void oppositeLineOrdersDoNotDeadlock() throws Exception {
        UUID a = variant();
        UUID b = variant();
        UUID w = warehouse(true);
        stock(a, w, 500);
        stock(b, w, 500);
        int rounds = 25;

        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> forward = () -> {
            start.await();
            for (int i = 0; i < rounds; i++) {
                reservations.reserve(UUID.randomUUID(), List.of(new Line(a, 1), new Line(b, 1)), TTL);
            }
            return rounds;
        };
        Callable<Integer> backward = () -> {
            start.await();
            for (int i = 0; i < rounds; i++) {
                reservations.reserve(UUID.randomUUID(), List.of(new Line(b, 1), new Line(a, 1)), TTL);
            }
            return rounds;
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<Integer> f1 = pool.submit(forward);
        Future<Integer> f2 = pool.submit(backward);
        start.countDown();
        assertThat(f1.get()).isEqualTo(rounds);
        assertThat(f2.get()).isEqualTo(rounds);
        pool.shutdown();

        assertThat(reserved(a)).isEqualTo(2 * rounds);
        assertThat(reserved(b)).isEqualTo(2 * rounds);
    }

    /** Her iş parçacığı kendi referansıyla 1 adet ayırmayı dener; kaçının başarılı olduğunu döner. */
    private int runConcurrently(int threads, UUID variantId) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    reservations.reserve(UUID.randomUUID(), List.of(new Line(variantId, 1)), TTL);
                    return true;
                } catch (ApiException e) {
                    assertThat(e.code()).isEqualTo("INSUFFICIENT_STOCK");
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
        return succeeded;
    }
}
