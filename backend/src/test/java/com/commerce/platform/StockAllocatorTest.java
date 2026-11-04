package com.commerce.platform;

import com.commerce.platform.inventory.application.StockAllocator;
import com.commerce.platform.inventory.application.StockAllocator.Line;
import com.commerce.platform.inventory.application.StockAllocator.Pick;
import com.commerce.platform.inventory.application.StockAllocator.Result;
import com.commerce.platform.inventory.application.StockAllocator.Slot;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class StockAllocatorTest {

    private final UUID v1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final UUID v2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private final UUID wA = UUID.randomUUID();
    private final UUID wB = UUID.randomUUID();

    private Slot slot(UUID variant, UUID warehouse, String code, int available) {
        return new Slot(UUID.randomUUID(), variant, warehouse, code, available);
    }

    private static Map<String, Integer> asMap(List<Pick> picks) {
        Map<String, Integer> m = new java.util.TreeMap<>();
        picks.forEach(p -> m.merge(p.warehouseCode() + ":" + p.variantId().toString().substring(35), p.quantity(), Integer::sum));
        return m;
    }

    @Test
    void aWarehouseThatCoversEverythingIsPreferredAndTiesGoByCode() {
        // Her iki depo da her şeyi karşılar; B'de çok daha fazla stok var ama kural: kod sırası (A önce).
        Result r = StockAllocator.allocate(List.of(new Line(v1, 1), new Line(v2, 1)),
            List.of(slot(v1, wB, "W-B", 500), slot(v2, wB, "W-B", 500), slot(v1, wA, "W-A", 5), slot(v2, wA, "W-A", 5)));
        assertThat(r.ok()).isTrue();
        assertThat(asMap(r.picks())).containsOnlyKeys("W-A:1", "W-A:2");
    }

    @Test
    void splitsAcrossWarehousesWhenNoneCoversAllAndMinimizesTheNumberOfWarehousesGreedily() {
        Result r = StockAllocator.allocate(List.of(new Line(v1, 3), new Line(v2, 2)),
            List.of(slot(v1, wA, "W-A", 5), slot(v2, wA, "W-A", 1), slot(v1, wB, "W-B", 1), slot(v2, wB, "W-B", 4)));
        assertThat(r.ok()).isTrue();
        // v1: A'dan 3. v2: önce kullanılmış depo A (1 adet), kalan 1 adet B'den.
        assertThat(asMap(r.picks())).containsEntry("W-A:1", 3).containsEntry("W-A:2", 1).containsEntry("W-B:2", 1).hasSize(3);
    }

    @Test
    void oneLineCanSpreadOverSeveralWarehouses() {
        Result r = StockAllocator.allocate(List.of(new Line(v1, 6)), List.of(slot(v1, wA, "W-A", 4), slot(v1, wB, "W-B", 3)));
        assertThat(r.ok()).isTrue();
        assertThat(asMap(r.picks())).containsEntry("W-A:1", 4).containsEntry("W-B:1", 2);
    }

    @Test
    void shortagesReportTheTotalAvailableAndAllocateNothing() {
        Result r = StockAllocator.allocate(List.of(new Line(v1, 10), new Line(v2, 1)),
            List.of(slot(v1, wA, "W-A", 4), slot(v1, wB, "W-B", 3)));
        assertThat(r.ok()).isFalse();
        assertThat(r.picks()).isEmpty();
        assertThat(r.shortages()).containsEntry(v1, 7).containsEntry(v2, 0);
    }

    @Test
    void emptyOrZeroStockSlotsAreIgnored() {
        Result r = StockAllocator.allocate(List.of(new Line(v1, 1)), List.of(slot(v1, wA, "W-A", 0), slot(v1, wB, "W-B", 2)));
        assertThat(r.ok()).isTrue();
        assertThat(asMap(r.picks())).containsOnlyKeys("W-B:1");
    }

    @Test
    void duplicateLinesAreMerged() {
        Result r = StockAllocator.allocate(List.of(new Line(v1, 2), new Line(v1, 3)), List.of(slot(v1, wA, "W-A", 10)));
        assertThat(r.picks()).hasSize(1);
        assertThat(r.picks().get(0).quantity()).isEqualTo(5);
    }

    @Test
    void theResultDoesNotDependOnInputOrder() {
        List<Line> lines = new ArrayList<>(List.of(new Line(v1, 3), new Line(v2, 2)));
        List<Slot> slots = new ArrayList<>(List.of(slot(v1, wA, "W-A", 5), slot(v2, wA, "W-A", 1),
            slot(v1, wB, "W-B", 1), slot(v2, wB, "W-B", 4)));
        Map<String, Integer> expected = asMap(StockAllocator.allocate(lines, slots).picks());
        for (int i = 0; i < 10; i++) {
            Collections.shuffle(lines);
            Collections.shuffle(slots);
            assertThat(asMap(StockAllocator.allocate(lines, slots).picks())).isEqualTo(expected);
        }
        assertThat(new HashSet<>(expected.values())).isNotEmpty();
    }
}
