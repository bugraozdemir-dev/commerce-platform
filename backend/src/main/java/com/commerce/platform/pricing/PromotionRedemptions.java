package com.commerce.platform.pricing;

import com.commerce.platform.pricing.infrastructure.PromotionStore;
import com.commerce.platform.shared.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Kampanya kullanımını sipariş işleminin İÇİNDE kaydeder (ADR-0020). İşlem yoksa hata verir. */
@Service
public class PromotionRedemptions {

    public record Redemption(UUID promotionId, String name, String couponCode, long discountMinor) {}

    private final PromotionStore store;

    PromotionRedemptions(PromotionStore store) {
        this.store = store;
    }

    /**
     * Kampanya satırlarını kimlik sırasıyla kilitler, limitleri yeniden sayar ve kullanımı yazar. Limit aşılmışsa 409 PRICE_CHANGED
     * fırlatır; çağıranın işlemi (sipariş + stok dahil) geri alınır.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void redeem(UUID orderId, UUID customerId, List<Redemption> applied) {
        if (applied.isEmpty()) {
            return;
        }
        List<UUID> ids = applied.stream().map(Redemption::promotionId).distinct().sorted().toList();
        List<PromotionStore.Limits> locked = store.lockForRedeem(ids);
        if (locked.size() != ids.size()) {
            throw exhausted();
        }
        Map<UUID, Long> total = store.totalUsage(locked.stream().filter(l -> l.total() != null).map(PromotionStore.Limits::id).toList());
        Map<UUID, Long> perCustomer = customerId == null ? Map.of()
            : store.customerUsage(locked.stream().filter(l -> l.perCustomer() != null).map(PromotionStore.Limits::id).toList(), customerId);
        for (PromotionStore.Limits l : locked) {
            if (l.total() != null && total.getOrDefault(l.id(), 0L) >= l.total()) {
                throw exhausted();
            }
            if (l.perCustomer() != null && (customerId == null || perCustomer.getOrDefault(l.id(), 0L) >= l.perCustomer())) {
                throw exhausted();
            }
        }
        for (Redemption r : applied) {
            store.insertRedemption(orderId, r.promotionId(), customerId, r.discountMinor());
        }
    }

    private static ApiException exhausted() {
        return ApiException.conflict("PRICE_CHANGED", "Bir kampanyanın kullanım hakkı tükendi; fiyatlar değişti. Lütfen yeni teklifi inceleyip tekrar onaylayın.");
    }
}
