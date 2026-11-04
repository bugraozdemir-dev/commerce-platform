package com.commerce.platform.pricing;

import com.commerce.platform.catalog.CatalogTargeting;
import com.commerce.platform.identity.CustomerGroups;
import com.commerce.platform.pricing.application.CouponCodes;
import com.commerce.platform.pricing.application.PromotionEngine;
import com.commerce.platform.pricing.infrastructure.PromotionStore;
import com.commerce.platform.shared.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/**
 * Sepetin kampanyalı fiyatı (ADR-0010, ADR-0020): liste fiyatı + otomatik kampanyalar + isteğe bağlı kupon + müşteri grubu.
 * Fiyatın tek sahibi pricing'tir; çağıranlar indirimi kendileri hesaplamaz.
 */
@Service
public class CartPricing {

    /** counted=false: kalem görüntülenir (birim fiyat) ama toplama ve kampanyalara dahil edilmez (örn. satışta olmayan ürün). */
    public record Item(UUID variantId, int quantity, boolean counted) {}

    /** unitPriceMinor: indirim ÖNCESİ birim fiyat. lineTotalMinor = unitPriceMinor * adet - discountMinor. */
    public record PricedLine(UUID variantId, int quantity, long listUnitPriceMinor, long unitPriceMinor, long discountMinor,
                             long lineTotalMinor, BigDecimal taxRatePercent) {}

    public record AppliedPromotion(UUID promotionId, String name, String couponCode, long discountMinor) {}

    /** status: APPLIED | SUPERSEDED | INVALID. reason: INVALID/SUPERSEDED için neden kodu (null: APPLIED). */
    public record Coupon(String code, String status, String reason, String message) {}

    /** itemsSubtotalMinor yalnızca counted kalemlerin indirim öncesi toplamıdır. coupon: kupon verilmediyse null. */
    public record PricedCart(List<PricedLine> lines, List<AppliedPromotion> applied, long itemsSubtotalMinor, long discountMinor,
                             String currency, Coupon coupon) {}

    private record Evaluated(PromotionEngine.Result result, Coupon coupon) {}

    private static final Map<String, String> MESSAGES = Map.ofEntries(
        Map.entry("UNKNOWN", "Kupon kodu geçersiz."),
        Map.entry("NOT_STARTED", "Bu kupon henüz geçerli değil."),
        Map.entry("EXPIRED", "Bu kuponun süresi dolmuş."),
        Map.entry("LOGIN_REQUIRED", "Bu kuponu kullanmak için giriş yapmalısınız."),
        Map.entry("NOT_ELIGIBLE", "Bu kupon hesabınız için geçerli değil."),
        Map.entry("EXHAUSTED", "Bu kuponun kullanım hakkı tükenmiş."),
        Map.entry("LIMIT_REACHED", "Bu kuponu kullanım hakkınızı doldurdunuz."),
        Map.entry("NOT_APPLICABLE", "Bu kupon sepetinizdeki ürünlerde geçerli değil."),
        Map.entry("MINIMUM_NOT_MET", "Bu kupon için sepet tutarı yeterli değil."),
        Map.entry("DISCOUNT_CAP_REACHED", "Azami indirim sınırına ulaşıldığı için kupon uygulanamadı."),
        Map.entry("BETTER_OFFER", "Sepetinizde daha avantajlı bir kampanya zaten uygulanıyor."));

    private final PriceQuotes priceQuotes;
    private final CatalogTargeting catalogTargeting;
    private final CustomerGroups customerGroups;
    private final PromotionStore store;
    private final int maxTotalBps;

    CartPricing(PriceQuotes priceQuotes, CatalogTargeting catalogTargeting, CustomerGroups customerGroups, PromotionStore store,
                @Value("${app.pricing.max-total-discount-percent:70}") int maxTotalPercent) {
        if (maxTotalPercent < 0 || maxTotalPercent > 100) {
            throw new IllegalArgumentException("app.pricing.max-total-discount-percent 0-100 arasında olmalı");
        }
        this.priceQuotes = priceQuotes;
        this.catalogTargeting = catalogTargeting;
        this.customerGroups = customerGroups;
        this.store = store;
        this.maxTotalBps = maxTotalPercent * 100;
    }

    public PricedCart price(List<Item> items, UUID customerId, String couponCode) {
        List<UUID> variantIds = items.stream().map(Item::variantId).distinct().toList();
        Map<UUID, PriceQuotes.UnitPrice> prices = priceQuotes.unitPrices(variantIds);

        String currency = null;
        for (Item item : items) {
            PriceQuotes.UnitPrice p = prices.get(item.variantId());
            if (p == null) {
                throw ApiException.conflict("CART_HAS_ISSUES", "Sepetinizdeki bir ürünün fiyatı bulunamadı. Sepeti güncelleyin.");
            }
            if (currency == null) {
                currency = p.currency();
            } else if (!currency.equals(p.currency())) {
                throw ApiException.conflict("MIXED_CURRENCY", "Sepette farklı para birimleri var.");
            }
        }

        List<UUID> countedIds = items.stream().filter(Item::counted).map(Item::variantId).distinct().toList();
        Map<UUID, CatalogTargeting.Targeting> targeting = catalogTargeting.forVariants(countedIds);
        List<PromotionEngine.Line> engineLines = new ArrayList<>();
        for (Item item : items) {
            if (!item.counted()) {
                continue;
            }
            PriceQuotes.UnitPrice p = prices.get(item.variantId());
            CatalogTargeting.Targeting t = targeting.get(item.variantId());
            engineLines.add(new PromotionEngine.Line(item.variantId(), t == null ? null : t.productId(),
                t == null ? null : t.brandId(), t == null ? Set.of() : t.categoryIds(),
                Math.multiplyExact(p.finalPriceMinor(), (long) item.quantity())));
        }

        Evaluated evaluated = evaluate(engineLines, customerId, CouponCodes.normalize(couponCode));
        long[] lineDiscounts = evaluated.result().lineDiscounts();

        List<PricedLine> lines = new ArrayList<>();
        long subtotal = 0;
        long discount = 0;
        int k = 0;
        for (Item item : items) {
            PriceQuotes.UnitPrice p = prices.get(item.variantId());
            long gross = Math.multiplyExact(p.finalPriceMinor(), (long) item.quantity());
            long lineDiscount = item.counted() ? lineDiscounts[k++] : 0;
            if (item.counted()) {
                subtotal += gross;
                discount += lineDiscount;
            }
            lines.add(new PricedLine(item.variantId(), item.quantity(), p.listPriceMinor(), p.finalPriceMinor(), lineDiscount,
                gross - lineDiscount, p.taxRatePercent()));
        }
        List<AppliedPromotion> applied = evaluated.result().applied().stream()
            .map(a -> new AppliedPromotion(a.promotionId(), a.name(), a.couponCode(), a.discountMinor())).toList();
        return new PricedCart(lines, applied, subtotal, discount, currency == null ? "TRY" : currency, evaluated.coupon());
    }

    private Evaluated evaluate(List<PromotionEngine.Line> lines, UUID customerId, String code) {
        Instant now = Instant.now();
        Set<UUID> myGroups = customerId == null ? Set.of() : customerGroups.activeGroupIds(customerId);

        List<PromotionStore.PromotionRow> rows = new ArrayList<>(store.activeAutomatic());
        PromotionStore.PromotionRow couponRow = null;
        String couponReason = null;
        if (code != null) {
            couponRow = store.findByCoupon(code).orElse(null);
            if (couponRow == null || !couponRow.active()) {
                couponReason = "UNKNOWN";
            } else if (couponRow.startsAt() != null && now.isBefore(couponRow.startsAt())) {
                couponReason = "NOT_STARTED";
            } else if (couponRow.endsAt() != null && !now.isBefore(couponRow.endsAt())) {
                couponReason = "EXPIRED";
            } else {
                rows.add(couponRow);
            }
        }

        List<UUID> ids = rows.stream().map(PromotionStore.PromotionRow::id).toList();
        Map<UUID, Set<UUID>> groups = store.groups(ids);
        Map<UUID, Set<PromotionEngine.Target>> targets = store.targets(ids);
        Map<UUID, Long> totalUsage = store.totalUsage(rows.stream().filter(r -> r.usageLimitTotal() != null)
            .map(PromotionStore.PromotionRow::id).toList());
        Map<UUID, Long> customerUsage = customerId == null ? Map.of() : store.customerUsage(rows.stream()
            .filter(r -> r.usageLimitPerCustomer() != null).map(PromotionStore.PromotionRow::id).toList(), customerId);

        List<PromotionEngine.Rule> rules = new ArrayList<>();
        for (PromotionStore.PromotionRow row : rows) {
            String blocked = blockReason(row, groups.getOrDefault(row.id(), Set.of()), customerId, myGroups, totalUsage, customerUsage);
            if (blocked != null) {
                if (row == couponRow) {
                    couponReason = blocked;
                }
                continue; // otomatik kampanyalar sessizce elenir
            }
            rules.add(toRule(row, targets.getOrDefault(row.id(), Set.of())));
        }

        PromotionEngine.Result result = PromotionEngine.evaluate(lines, rules, maxTotalBps);

        Coupon coupon = null;
        if (code != null) {
            if (couponReason != null) {
                coupon = coupon(code, "INVALID", couponReason);
            } else {
                PromotionEngine.Outcome outcome = result.outcomes().get(couponRow.id());
                coupon = switch (outcome == null ? PromotionEngine.Outcome.NO_ELIGIBLE_LINES : outcome) {
                    case APPLIED -> new Coupon(code, "APPLIED", null, "Kupon uygulandı.");
                    case SUPERSEDED -> coupon(code, "SUPERSEDED", "BETTER_OFFER");
                    case NO_ELIGIBLE_LINES -> coupon(code, "INVALID", "NOT_APPLICABLE");
                    case MINIMUM_NOT_MET -> coupon(code, "INVALID", "MINIMUM_NOT_MET");
                    case CAP_REACHED -> coupon(code, "INVALID", "DISCOUNT_CAP_REACHED");
                };
            }
        }
        return new Evaluated(result, coupon);
    }

    /** Kampanya bu müşteriye açık değilse nedenini döner (null: uygun). */
    private static String blockReason(PromotionStore.PromotionRow row, Set<UUID> groupIds, UUID customerId, Set<UUID> myGroups,
                                      Map<UUID, Long> totalUsage, Map<UUID, Long> customerUsage) {
        boolean needsLogin = row.usageLimitPerCustomer() != null || !groupIds.isEmpty();
        if (customerId == null && needsLogin) {
            return "LOGIN_REQUIRED";
        }
        if (!groupIds.isEmpty() && myGroups.stream().noneMatch(groupIds::contains)) {
            return "NOT_ELIGIBLE";
        }
        if (row.usageLimitTotal() != null && totalUsage.getOrDefault(row.id(), 0L) >= row.usageLimitTotal()) {
            return "EXHAUSTED";
        }
        if (row.usageLimitPerCustomer() != null && customerUsage.getOrDefault(row.id(), 0L) >= row.usageLimitPerCustomer()) {
            return "LIMIT_REACHED";
        }
        return null;
    }

    private static PromotionEngine.Rule toRule(PromotionStore.PromotionRow r, Set<PromotionEngine.Target> targets) {
        return new PromotionEngine.Rule(r.id(), r.name(), r.couponCode(), r.stackable(), r.priority(),
            PromotionEngine.EffectType.valueOf(r.effectType()), r.percentBps() == null ? 0 : r.percentBps(),
            r.amountMinor() == null ? 0 : r.amountMinor(), r.maxDiscountMinor(), r.minSubtotalMinor(), targets);
    }

    private static Coupon coupon(String code, String status, String reason) {
        return new Coupon(code, status, reason, MESSAGES.get(reason));
    }
}
