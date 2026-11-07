package com.commerce.platform.pricing.application;

import com.commerce.platform.admin.AdminAuditService;
import com.commerce.platform.admin.AdminPrincipal;
import com.commerce.platform.catalog.CatalogRefs;
import com.commerce.platform.identity.CustomerGroups;
import com.commerce.platform.pricing.api.PromotionRequest;
import com.commerce.platform.pricing.api.PromotionResponse;
import com.commerce.platform.pricing.api.TargetView;
import com.commerce.platform.pricing.infrastructure.PromotionStore;
import com.commerce.platform.shared.ApiException;
import com.commerce.platform.shared.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Service
@Transactional
public class PromotionAdminService {

    private record Prepared(String coupon, Integer percentBps, Long amountMinor, List<UUID> groupIds,
                            List<PromotionEngine.Target> targets) {}

    private final PromotionStore store;
    private final CustomerGroups customerGroups;
    private final CatalogRefs refs;
    private final AdminAuditService audit;

    PromotionAdminService(PromotionStore store, CustomerGroups customerGroups, CatalogRefs refs, AdminAuditService audit) {
        this.store = store;
        this.customerGroups = customerGroups;
        this.refs = refs;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public PageResponse<PromotionResponse> list(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<PromotionResponse> items = toResponses(store.page(safeSize, safePage * safeSize));
        long total = store.count();
        return new PageResponse<>(items, safePage, safeSize, total, (int) Math.ceil(total / (double) safeSize));
    }

    @Transactional(readOnly = true)
    public PromotionResponse get(UUID id) {
        PromotionStore.PromotionRow row = store.find(id).orElseThrow(() -> ApiException.notFound("Kampanya"));
        return toResponses(List.of(row)).get(0);
    }

    public PromotionResponse create(AdminPrincipal admin, PromotionRequest r) {
        Prepared p = prepare(r);
        if (p.coupon() != null && store.findByCoupon(p.coupon()).isPresent()) {
            throw ApiException.conflict("COUPON_CODE_TAKEN", "Bu kupon kodu zaten kullanılıyor.");
        }
        UUID id = UUID.randomUUID();
        store.insert(row(id, r, p, null));
        store.replaceGroups(id, p.groupIds());
        store.replaceTargets(id, p.targets());
        Map<String, Object> details = new HashMap<>();
        details.put("name", r.name().trim());
        details.put("coupon", p.coupon());
        details.put("effect", r.effectType().name());
        audit.record(admin, "PROMOTION_CREATED", "PROMOTION", id.toString(), details);
        return get(id);
    }

    public PromotionResponse update(AdminPrincipal admin, UUID id, PromotionRequest r) {
        PromotionStore.PromotionRow existing = store.find(id).orElseThrow(() -> ApiException.notFound("Kampanya"));
        Prepared p = prepare(r);
        if (!Objects.equals(p.coupon(), existing.couponCode())) {
            throw ApiException.badRequest("COUPON_CODE_IMMUTABLE", "Kupon kodu değiştirilemez; yeni kampanya oluşturun.");
        }
        store.update(row(id, r, p, existing.createdAt()));
        store.replaceGroups(id, p.groupIds());
        store.replaceTargets(id, p.targets());
        Map<String, Object> details = new HashMap<>();
        details.put("name", r.name().trim());
        details.put("coupon", p.coupon());
        details.put("active", r.active());
        audit.record(admin, "PROMOTION_UPDATED", "PROMOTION", id.toString(), details);
        return get(id);
    }

    // ---------- doğrulama
    private Prepared prepare(PromotionRequest r) {
        if (r.startsAt() != null && r.endsAt() != null && !r.endsAt().isAfter(r.startsAt())) {
            throw ApiException.badRequest("INVALID_WINDOW", "Bitiş zamanı başlangıçtan sonra olmalı.");
        }
        Integer bps = null;
        Long amount = null;
        if (r.effectType() == PromotionEngine.EffectType.PERCENT) {
            if (r.percent() == null || r.amountMinor() != null) {
                throw ApiException.badRequest("INVALID_EFFECT", "Yüzde indiriminde yalnızca 'percent' verilmeli.");
            }
            bps = r.percent().movePointRight(2).intValueExact();
        } else {
            if (r.amountMinor() == null || r.percent() != null) {
                throw ApiException.badRequest("INVALID_EFFECT", "Tutar indiriminde yalnızca 'amountMinor' verilmeli.");
            }
            amount = r.amountMinor();
        }

        Set<String> codes = new LinkedHashSet<>();
        if (r.groupCodes() != null) {
            r.groupCodes().forEach(c -> codes.add(c.trim().toUpperCase(Locale.ROOT)));
        }
        Map<String, UUID> groupIds = customerGroups.idsByCode(codes);
        for (String code : codes) {
            if (!groupIds.containsKey(code)) {
                throw ApiException.badRequest("GROUP_NOT_FOUND", "Müşteri grubu bulunamadı: " + code);
            }
        }

        Set<PromotionEngine.Target> targets = new LinkedHashSet<>();
        if (r.targets() != null) {
            r.targets().forEach(t -> targets.add(new PromotionEngine.Target(t.type(), t.id())));
        }
        Map<PromotionEngine.TargetType, List<UUID>> byType = new EnumMap<>(PromotionEngine.TargetType.class);
        targets.forEach(t -> byType.computeIfAbsent(t.type(), k -> new ArrayList<>()).add(t.id()));
        byType.forEach((type, ids) -> {
            if (!refs.missing(CatalogRefs.Kind.valueOf(type.name()), ids).isEmpty()) {
                throw ApiException.badRequest("TARGET_NOT_FOUND", "Hedefte bulunamayan " + type.name().toLowerCase(Locale.ROOT) + " kaydı var.");
            }
        });
        return new Prepared(CouponCodes.normalize(r.couponCode()), bps, amount, new ArrayList<>(groupIds.values()), new ArrayList<>(targets));
    }

    private static PromotionStore.PromotionRow row(UUID id, PromotionRequest r, Prepared p, Instant createdAt) {
        return new PromotionStore.PromotionRow(id, r.name().trim(), blankToNull(r.description()), p.coupon(), r.active(),
            r.startsAt(), r.endsAt(), r.priority(), r.stackable(), r.effectType().name(), p.percentBps(), p.amountMinor(),
            r.maxDiscountMinor(), r.minSubtotalMinor(), r.usageLimitTotal(), r.usageLimitPerCustomer(), createdAt);
    }

    // ---------- görünüm
    private List<PromotionResponse> toResponses(List<PromotionStore.PromotionRow> rows) {
        List<UUID> ids = rows.stream().map(PromotionStore.PromotionRow::id).toList();
        Map<UUID, Set<UUID>> groupIds = store.groups(ids);
        Map<UUID, Set<PromotionEngine.Target>> targets = store.targets(ids);
        Map<UUID, Long> usage = store.totalUsage(ids);
        Map<UUID, String> codes = customerGroups.codesById(groupIds.values().stream().flatMap(Set::stream).distinct().toList());

        Map<PromotionEngine.TargetType, Set<UUID>> targetIds = new EnumMap<>(PromotionEngine.TargetType.class);
        targets.values().forEach(set -> set.forEach(t -> targetIds.computeIfAbsent(t.type(), k -> new HashSet<>()).add(t.id())));
        Map<PromotionEngine.TargetType, Map<UUID, String>> names = new EnumMap<>(PromotionEngine.TargetType.class);
        targetIds.forEach((type, set) -> names.put(type, refs.names(CatalogRefs.Kind.valueOf(type.name()), set)));

        Instant now = Instant.now();
        return rows.stream().map(r -> new PromotionResponse(r.id(), r.name(), r.description(), r.couponCode(), r.active(),
            state(r, now), r.startsAt(), r.endsAt(), r.priority(), r.stackable(), PromotionEngine.EffectType.valueOf(r.effectType()),
            r.percentBps() == null ? null : BigDecimal.valueOf(r.percentBps(), 2), r.amountMinor(), r.maxDiscountMinor(),
            r.minSubtotalMinor(), r.usageLimitTotal(), r.usageLimitPerCustomer(),
            groupIds.getOrDefault(r.id(), Set.of()).stream().map(codes::get).filter(Objects::nonNull).sorted().toList(),
            targets.getOrDefault(r.id(), Set.of()).stream()
                .map(t -> new TargetView(t.type(), t.id(), names.getOrDefault(t.type(), Map.of()).get(t.id())))
                .sorted(Comparator.comparing((TargetView t) -> t.type()).thenComparing(TargetView::id)).toList(),
            usage.getOrDefault(r.id(), 0L), r.createdAt())).toList();
    }

    private static String state(PromotionStore.PromotionRow r, Instant now) {
        if (!r.active()) {
            return "INACTIVE";
        }
        if (r.startsAt() != null && now.isBefore(r.startsAt())) {
            return "SCHEDULED";
        }
        if (r.endsAt() != null && !now.isBefore(r.endsAt())) {
            return "ENDED";
        }
        return "ACTIVE";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
