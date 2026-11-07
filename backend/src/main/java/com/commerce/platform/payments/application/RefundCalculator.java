package com.commerce.platform.payments.application;

import com.commerce.platform.shared.ApiException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Kalem iadesi hesabı (ADR-0022). Tutar, indirimli kalem toplamından KÜMÜLATİF hesaplanır: floor(kalemToplamı * toplamİadeAdedi / adet).
 * Parçalı iadeler toplamda tam kalem tutarına eşittir (kuruş kayması olmaz).
 */
public final class RefundCalculator {

    public record ItemState(UUID orderItemId, int quantity, long lineTotalMinor, int refundedQuantity) {}

    public record Request(UUID orderItemId, int quantity) {}

    public record Line(UUID orderItemId, int quantity, long amountMinor) {}

    private RefundCalculator() {}

    /** İlk 'units' birimin toplam iade tutarı. */
    public static long cumulative(long lineTotalMinor, int quantity, int units) {
        return Math.multiplyExact(lineTotalMinor, (long) units) / quantity;
    }

    public static List<Line> compute(List<ItemState> items, List<Request> requests) {
        Map<UUID, ItemState> byId = new HashMap<>();
        items.forEach(i -> byId.put(i.orderItemId(), i));
        Set<UUID> seen = new HashSet<>();
        List<Line> out = new ArrayList<>();
        for (Request r : requests) {
            ItemState state = byId.get(r.orderItemId());
            if (state == null) {
                throw ApiException.badRequest("REFUND_LINE_UNKNOWN", "İade kalemi bu siparişe ait değil.");
            }
            if (!seen.add(r.orderItemId())) {
                throw ApiException.badRequest("DUPLICATE_REFUND_LINE", "Aynı kalem istekte birden fazla kez geçiyor.");
            }
            if (r.quantity() <= 0) {
                throw ApiException.badRequest("INVALID_QUANTITY", "İade adedi en az 1 olmalı.");
            }
            int remaining = state.quantity() - state.refundedQuantity();
            if (r.quantity() > remaining) {
                throw ApiException.conflict("REFUND_QUANTITY_EXCEEDED", "İade edilebilecek en fazla " + remaining + " adet kaldı.");
            }
            long amount = cumulative(state.lineTotalMinor(), state.quantity(), state.refundedQuantity() + r.quantity())
                - cumulative(state.lineTotalMinor(), state.quantity(), state.refundedQuantity());
            out.add(new Line(r.orderItemId(), r.quantity(), amount));
        }
        return out;
    }
}
