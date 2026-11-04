package com.commerce.platform.inventory.application;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Depo tahsisi (ADR-0018). Saf hesaptır: kilitli stok satırları verilir, hangi depodan ne kadar ayrılacağı döner.
 * 1) Tüm kalemleri karşılayan depo varsa o (depo koduna göre ilki). 2) Yoksa bölünür: kullanılmış depolar, sonra eldeki stoğu çok olan, sonra kod.
 */
public final class StockAllocator {

    public record Line(UUID variantId, int quantity) {}

    public record Slot(UUID itemId, UUID variantId, UUID warehouseId, String warehouseCode, int available) {}

    public record Pick(UUID itemId, UUID variantId, UUID warehouseId, String warehouseCode, int quantity) {}

    /** shortages: yetersiz varyant -> tüm depolardaki toplam kullanılabilir miktar. Boşsa başarılıdır. */
    public record Result(List<Pick> picks, Map<UUID, Integer> shortages) {
        public boolean ok() {
            return shortages.isEmpty();
        }
    }

    private StockAllocator() {}

    public static Result allocate(List<Line> lines, List<Slot> slots) {
        Map<UUID, Integer> wanted = new TreeMap<>();
        for (Line l : lines) {
            wanted.merge(l.variantId(), l.quantity(), Integer::sum);
        }
        if (wanted.isEmpty()) {
            return new Result(List.of(), Map.of());
        }

        Map<UUID, List<Slot>> byVariant = new HashMap<>();
        Map<String, Map<UUID, Slot>> byWarehouse = new TreeMap<>(); // depo koduna göre sıralı
        for (Slot s : slots) {
            if (s.available() <= 0) {
                continue;
            }
            byVariant.computeIfAbsent(s.variantId(), k -> new ArrayList<>()).add(s);
            byWarehouse.computeIfAbsent(s.warehouseCode(), k -> new HashMap<>()).put(s.variantId(), s);
        }

        // 1) Tek depo
        for (Map<UUID, Slot> warehouse : byWarehouse.values()) {
            boolean coversAll = wanted.entrySet().stream().allMatch(e -> {
                Slot s = warehouse.get(e.getKey());
                return s != null && s.available() >= e.getValue();
            });
            if (coversAll) {
                List<Pick> picks = new ArrayList<>();
                wanted.forEach((variantId, qty) -> {
                    Slot s = warehouse.get(variantId);
                    picks.add(new Pick(s.itemId(), variantId, s.warehouseId(), s.warehouseCode(), qty));
                });
                return new Result(picks, Map.of());
            }
        }

        // 2) Bölünmüş tahsis
        List<Pick> picks = new ArrayList<>();
        Map<UUID, Integer> shortages = new TreeMap<>();
        Set<UUID> usedWarehouses = new HashSet<>();
        for (Map.Entry<UUID, Integer> e : wanted.entrySet()) {
            List<Slot> candidates = new ArrayList<>(byVariant.getOrDefault(e.getKey(), List.of()));
            candidates.sort(Comparator
                .comparing((Slot s) -> !usedWarehouses.contains(s.warehouseId()))      // kullanılmış depo önce
                .thenComparing(Slot::available, Comparator.reverseOrder())              // sonra stoğu çok olan
                .thenComparing(Slot::warehouseCode));                                   // sonra kod (deterministik)
            int total = candidates.stream().mapToInt(Slot::available).sum();
            if (total < e.getValue()) {
                shortages.put(e.getKey(), total);
                continue;
            }
            int remaining = e.getValue();
            for (Slot s : candidates) {
                if (remaining == 0) {
                    break;
                }
                int take = Math.min(s.available(), remaining);
                picks.add(new Pick(s.itemId(), e.getKey(), s.warehouseId(), s.warehouseCode(), take));
                usedWarehouses.add(s.warehouseId());
                remaining -= take;
            }
        }
        return shortages.isEmpty() ? new Result(picks, Map.of()) : new Result(List.of(), shortages);
    }
}
