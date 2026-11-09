package com.commerce.platform.payments;

import com.commerce.platform.payments.infrastructure.RefundStore;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/** Kalem başına iade edilen (başarısız olmayan) adetler: gönderilebilir miktarı hesaplamak için. */
@Service
public class RefundedQuantities {

    private final RefundStore refunds;

    RefundedQuantities(RefundStore refunds) {
        this.refunds = refunds;
    }

    public Map<UUID, Integer> forOrder(UUID orderId) {
        return refunds.refundedQuantities(orderId);
    }
}
