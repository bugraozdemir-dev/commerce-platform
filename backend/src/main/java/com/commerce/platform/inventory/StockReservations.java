package com.commerce.platform.inventory;

import com.commerce.platform.catalog.VariantLookup;
import com.commerce.platform.inventory.application.StockAllocator;
import com.commerce.platform.shared.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Süreli stok rezervasyonu ve depo tahsisi (ADR-0018). Çağıranın işlemine katılır (REQUIRED): sipariş oluşturma ile
 * rezervasyon aynı işlemde yapılabilir. Referans (checkout oturumu/sipariş) başına idempotenttir.
 */
@Service
public class StockReservations {

    private static final Logger log = LoggerFactory.getLogger(StockReservations.class);
    private static final int MAX_QUANTITY = 10_000;
    private static final String EXPIRABLE = "status = 'ACTIVE' and not on_hold and expires_at <= now()";
    private static final String OPEN = "status in ('ACTIVE','COMMITTED')";

    public record Line(UUID variantId, int quantity) {}

    public record Allocation(UUID variantId, UUID warehouseId, String warehouseCode, int quantity) {}

    /** expiresAt: ACTIVE rezervasyonun bitişi (COMMITTED ise null). split: birden fazla depodan ayrıldı mı. */
    public record Reservation(UUID referenceId, List<Allocation> allocations, Instant expiresAt, boolean split) {}

    private record Row(UUID variantId, UUID warehouseId, String warehouseCode, int quantity, Instant expiresAt) {}

    private final JdbcTemplate jdbc;
    private final VariantLookup catalog;
    private final TransactionTemplate tx;

    StockReservations(JdbcTemplate jdbc, VariantLookup catalog, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** 400 NO_LINES/INVALID_QUANTITY, 409 INSUFFICIENT_STOCK (ayrıntı: SKU -> kalan), 409 RESERVATION_MISMATCH. */
    @Transactional
    public Reservation reserve(UUID referenceId, List<Line> lines, Duration ttl) {
        if (lines == null || lines.isEmpty()) {
            throw ApiException.badRequest("NO_LINES", "Rezervasyon için kalem gerekli.");
        }
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl pozitif olmalı");
        }
        Map<UUID, Integer> wanted = new TreeMap<>();
        for (Line l : lines) {
            if (l.quantity() <= 0 || l.quantity() > MAX_QUANTITY) {
                throw ApiException.badRequest("INVALID_QUANTITY", "Miktar 1 ile " + MAX_QUANTITY + " arasında olmalı.");
            }
            wanted.merge(l.variantId(), l.quantity(), Integer::sum);
        }

        lockReference(referenceId);

        List<Row> existing = openRows(referenceId);
        if (!existing.isEmpty()) { // idempotent: aynı kalemler -> mevcut rezervasyon, farklıysa çakışma
            Map<UUID, Integer> held = new TreeMap<>();
            existing.forEach(r -> held.merge(r.variantId(), r.quantity(), Integer::sum));
            if (!held.equals(wanted)) {
                throw ApiException.conflict("RESERVATION_MISMATCH", "Bu referans için farklı kalemlerle rezervasyon zaten var.");
            }
            return toReservation(referenceId, existing);
        }

        // Kilit sırası: (variant_id, warehouse_id). Tahsis, kilitlenmiş tutarlı veriyle hesaplanır.
        List<StockAllocator.Slot> slots = jdbc.query(
            "select i.id, i.variant_id, i.warehouse_id, w.code, i.on_hand - i.reserved as available "
                + "from inventory_items i join warehouses w on w.id = i.warehouse_id "
                + "where i.variant_id in (" + placeholders(wanted.size()) + ") and w.is_active "
                + "order by i.variant_id, i.warehouse_id for update of i",
            (rs, n) -> new StockAllocator.Slot(rs.getObject("id", UUID.class), rs.getObject("variant_id", UUID.class),
                rs.getObject("warehouse_id", UUID.class), rs.getString("code"), rs.getInt("available")),
            wanted.keySet().toArray());

        StockAllocator.Result result = StockAllocator.allocate(
            wanted.entrySet().stream().map(e -> new StockAllocator.Line(e.getKey(), e.getValue())).toList(), slots);
        if (!result.ok()) {
            throw insufficient(result.shortages());
        }

        OffsetDateTime expiresAt = null;
        List<Allocation> allocations = new ArrayList<>();
        for (StockAllocator.Pick p : result.picks()) {
            int updated = jdbc.update("update inventory_items set reserved = reserved + ?, updated_at = now() "
                + "where id = ? and on_hand - reserved >= ?", p.quantity(), p.itemId(), p.quantity());
            if (updated != 1) {
                throw new IllegalStateException("Kilitli stok satırı güncellenemedi (tutarsızlık)");
            }
            expiresAt = jdbc.queryForObject("insert into stock_reservations (id, reference_id, inventory_item_id, quantity, expires_at) "
                    + "values (?, ?, ?, ?, now() + make_interval(secs => ?)) returning expires_at",
                OffsetDateTime.class, UUID.randomUUID(), referenceId, p.itemId(), p.quantity(), (double) ttl.toSeconds());
            allocations.add(new Allocation(p.variantId(), p.warehouseId(), p.warehouseCode(), p.quantity()));
        }
        boolean split = allocations.stream().map(Allocation::warehouseId).distinct().count() > 1;
        return new Reservation(referenceId, allocations, expiresAt == null ? null : expiresAt.toInstant(), split);
    }

    /** ACTIVE -> COMMITTED (stok ayrılı kalır, süre kalkar). Zaten COMMITTED ise sessizce başarılı. Süresi dolmuş/bırakılmışsa 409 RESERVATION_NOT_ACTIVE. */
    @Transactional
    public void commit(UUID referenceId) {
        lockReference(referenceId);
        int updated = jdbc.update("update stock_reservations set status = 'COMMITTED', expires_at = null, on_hold = false, "
            + "updated_at = now() where reference_id = ? and status = 'ACTIVE'", referenceId);
        if (updated == 0) {
            requireCommittedOrFail(referenceId);
        }
    }

    /** Ödeme sonucu belirsizken süre dolumu işini devre dışı bırakır. commit/release işareti temizler. */
    @Transactional
    public void hold(UUID referenceId) {
        lockReference(referenceId);
        int updated = jdbc.update("update stock_reservations set on_hold = true, updated_at = now() "
            + "where reference_id = ? and status = 'ACTIVE'", referenceId);
        if (updated == 0) {
            requireCommittedOrFail(referenceId);
        }
    }

    /** ACTIVE/COMMITTED -> RELEASED ve stok serbest. İdempotent: serbest bırakılan satır sayısını döner (0 olabilir). */
    @Transactional
    public int release(UUID referenceId) {
        lockReference(referenceId);
        return close(referenceId, "RELEASED", OPEN);
    }

    /** commit'in hatasız sürümü: ACTIVE -> COMMITTED. Zaten COMMITTED ise true. Açık rezervasyon yoksa (süresi dolmuş/bırakılmış) false; istisna fırlatmaz. */
    @Transactional
    public boolean tryCommit(UUID referenceId) {
        lockReference(referenceId);
        int updated = jdbc.update("update stock_reservations set status = 'COMMITTED', expires_at = null, on_hold = false, "
            + "updated_at = now() where reference_id = ? and status = 'ACTIVE'", referenceId);
        if (updated > 0) {
            return true;
        }
        Integer committed = jdbc.queryForObject("select count(*) from stock_reservations where reference_id = ? and status = 'COMMITTED'",
            Integer.class, referenceId);
        return committed != null && committed > 0;
    }

    /** Ödeme denemesi bitince (başarısız/iptal) bekleme işaretini kaldırır: normal süre dolumu yeniden işler. İdempotent. */
    @Transactional
    public void releaseHold(UUID referenceId) {
        lockReference(referenceId);
        jdbc.update("update stock_reservations set on_hold = false, updated_at = now() "
            + "where reference_id = ? and status = 'ACTIVE' and on_hold", referenceId);
    }

    /**
     * Sevkiyat: onaylı (COMMITTED) rezervasyondan sipariş referansı için bir varyantın adedini tüketir; on_hand ve reserved birlikte düşer, SHIPPED hareketi yazılır.
     * Yetmezse 409 (hiçbir şey kaydedilmez, çağıranın işlemi geri alınır).
     */
    /**
     * Sevkiyat: onaylı (COMMITTED) rezervasyondan sipariş referansı için bir varyantın adedini tüketir; on_hand ve reserved birlikte düşer,
     * SHIPPED nedenli SALE hareketi yazılır. Yetmezse 409 (hiçbir şey kaydedilmez, çağıranın işlemi geri alınır).
     */
    @Transactional
    public void consume(UUID referenceId, UUID variantId, int quantity) {
        lockReference(referenceId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
            select r.id, r.inventory_item_id, r.quantity - r.consumed_quantity - r.released_quantity as open
              from stock_reservations r join inventory_items i on i.id = r.inventory_item_id
             where r.reference_id = ? and i.variant_id = ? and r.status = 'COMMITTED'
               and r.quantity - r.consumed_quantity - r.released_quantity > 0
             order by i.warehouse_id for update of r""", referenceId, variantId);
        int left = quantity;
        for (Map<String, Object> row : rows) {
            if (left == 0) {
                break;
            }
            int take = Math.min(left, ((Number) row.get("open")).intValue());
            Object itemId = row.get("inventory_item_id");
            jdbc.update("update stock_reservations set consumed_quantity = consumed_quantity + ?, updated_at = now() where id = ?", take, row.get("id"));
            if (jdbc.update("update inventory_items set on_hand = on_hand - ?, reserved = reserved - ?, updated_at = now() "
                + "where id = ? and reserved >= ? and on_hand >= ?", take, take, itemId, take, take) != 1) {
                throw new IllegalStateException("Stok kalemi tutarsız (varyant " + variantId + ")");
            }
            Integer onHandAfter = jdbc.queryForObject("select on_hand from inventory_items where id = ?", Integer.class, itemId);
            jdbc.update("insert into stock_movements (id, inventory_item_id, movement_type, quantity_delta, on_hand_after, reason) values (?, ?, 'SALE', ?, ?, 'SHIPPED')",
                UUID.randomUUID(), itemId, -take, onHandAfter);
            left -= take;
        }
        if (left > 0) {
            throw ApiException.conflict("SHIPMENT_STOCK_NOT_RESERVED", "Bu sipariş için ayrılmış stok yetersiz (varyant " + variantId + ").");
        }
    }

    /** Her şey gönderildikten sonra artakalan rezervasyonu (kısmi iade edilmiş kalemler) serbest bırakır: raf stoğu değişmez, yalnızca reserved düşer. İdempotent. */
    @Transactional
    public void releaseRemainder(UUID referenceId) {
        lockReference(referenceId);
        List<Map<String, Object>> rows = jdbc.queryForList("""
            select r.id, r.inventory_item_id, r.quantity - r.consumed_quantity - r.released_quantity as open
              from stock_reservations r
             where r.reference_id = ? and r.status = 'COMMITTED'
               and r.quantity - r.consumed_quantity - r.released_quantity > 0
             order by r.inventory_item_id for update""", referenceId);
        for (Map<String, Object> row : rows) {
            int open = ((Number) row.get("open")).intValue();
            if (jdbc.update("update inventory_items set reserved = reserved - ?, updated_at = now() where id = ? and reserved >= ?",
                open, row.get("inventory_item_id"), open) != 1) {
                throw new IllegalStateException("Stok kalemi tutarsız (rezervasyon " + row.get("id") + ")");
            }
            jdbc.update("update stock_reservations set released_quantity = released_quantity + ?, updated_at = now() where id = ?", open, row.get("id"));
        }
    }

    /** Süresi dolmuş, bekleme işaretsiz ACTIVE rezervasyonları EXPIRED yapar. Referans başına ayrı işlem. İşlenen satır sayısını döner. */
    public int expireDue() {
        List<UUID> references = jdbc.queryForList("select distinct reference_id from stock_reservations where "
            + EXPIRABLE + " limit 100", UUID.class);
        int total = 0;
        for (UUID reference : references) {
            try {
                Integer n = tx.execute(status -> {
                    lockReference(reference);
                    return close(reference, "EXPIRED", EXPIRABLE);
                });
                total += n == null ? 0 : n;
            } catch (RuntimeException e) {
                log.error("Rezervasyon süre dolumu başarısız (referans {}); sonraki turda yeniden denenir", reference, e);
            }
        }
        return total;
    }

    // ---------- iç işlemler
    private int close(UUID referenceId, String newStatus, String condition) {
        Map<UUID, Integer> perItem = new LinkedHashMap<>();
        jdbc.query("""
            with before as (
                select id, quantity - consumed_quantity - released_quantity as open
                  from stock_reservations where reference_id = ? and %s for update)
            update stock_reservations r set status = ?, on_hold = false, closed_at = now(), updated_at = now(),
                   released_quantity = r.released_quantity + b.open
              from before b where r.id = b.id
            returning r.inventory_item_id, b.open as open_before""".formatted(condition),
            rs -> {
                perItem.merge(rs.getObject("inventory_item_id", UUID.class), rs.getInt("open_before"), Integer::sum);
            }, referenceId, newStatus);
        if (perItem.isEmpty()) {
            return 0;
        }
        List<UUID> ordered = jdbc.queryForList("select id from inventory_items where id in (" + placeholders(perItem.size())
            + ") order by variant_id, warehouse_id for update", UUID.class, perItem.keySet().toArray());
        for (UUID itemId : ordered) {
            int open = perItem.get(itemId);
            if (open > 0) {
                jdbc.update("update inventory_items set reserved = reserved - ?, updated_at = now() where id = ?", open, itemId);
            }
        }
        return perItem.size();
    }

    private void requireCommittedOrFail(UUID referenceId) {
        Map<String, Integer> counts = new HashMap<>();
        jdbc.query("select status, count(*) as n from stock_reservations where reference_id = ? group by status",
            rs -> {
                counts.put(rs.getString("status"), rs.getInt("n"));
            }, referenceId);
        if (counts.isEmpty()) {
            throw ApiException.notFound("Rezervasyon");
        }
        if (counts.getOrDefault("COMMITTED", 0) > 0 && counts.getOrDefault("ACTIVE", 0) == 0) {
            return; // zaten onaylı: idempotent
        }
        throw ApiException.conflict("RESERVATION_NOT_ACTIVE", "Rezervasyonun süresi dolmuş ya da serbest bırakılmış.");
    }

    private List<Row> openRows(UUID referenceId) {
        return jdbc.query("select i.variant_id, i.warehouse_id, w.code, r.quantity, r.expires_at "
                + "from stock_reservations r join inventory_items i on i.id = r.inventory_item_id "
                + "join warehouses w on w.id = i.warehouse_id where r." + OPEN + " and r.reference_id = ? "
                + "order by i.variant_id, i.warehouse_id",
            (rs, n) -> {
                OffsetDateTime expires = rs.getObject("expires_at", OffsetDateTime.class);
                return new Row(rs.getObject("variant_id", UUID.class), rs.getObject("warehouse_id", UUID.class),
                    rs.getString("code"), rs.getInt("quantity"), expires == null ? null : expires.toInstant());
            }, referenceId);
    }

    private static Reservation toReservation(UUID referenceId, List<Row> rows) {
        List<Allocation> allocations = rows.stream()
            .map(r -> new Allocation(r.variantId(), r.warehouseId(), r.warehouseCode(), r.quantity())).toList();
        Instant expiresAt = rows.stream().map(Row::expiresAt).filter(java.util.Objects::nonNull).min(Instant::compareTo).orElse(null);
        boolean split = allocations.stream().map(Allocation::warehouseId).distinct().count() > 1;
        return new Reservation(referenceId, allocations, expiresAt, split);
    }

    private ApiException insufficient(Map<UUID, Integer> shortages) {
        Map<UUID, VariantLookup.VariantInfo> infos = catalog.describe(shortages.keySet());
        Map<String, String> details = new LinkedHashMap<>();
        shortages.forEach((variantId, available) -> {
            VariantLookup.VariantInfo info = infos.get(variantId);
            details.put(info != null ? info.sku() : variantId.toString(),
                available <= 0 ? "Stokta yok" : "Stokta en fazla " + available + " adet var");
        });
        return ApiException.conflict("INSUFFICIENT_STOCK", "Bazı ürünler için stok yetersiz.", details);
    }

    /** Referans başına işlem düzeyinde kilit: aynı referansa gelen eşzamanlı işlemler sıraya girer. */
    private void lockReference(UUID referenceId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> {}, "stock-reservation:" + referenceId);
    }

    private static String placeholders(int n) {
        return String.join(",", Collections.nCopies(n, "?"));
    }
}
