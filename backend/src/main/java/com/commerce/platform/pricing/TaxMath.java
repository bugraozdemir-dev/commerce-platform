package com.commerce.platform.pricing;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * KDV dahil fiyattan KDV ayrıştırma (ADR-0017). Kuruş cinsinden tam sayı hesabı: net = HALF_UP(brüt * 100 / (100 + oran)),
 * KDV = brüt - net. DOĞRULANACAK (mali müşavir): yuvarlama yönteminin e-faturayla uyumu.
 */
public final class TaxMath {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private TaxMath() {}

    public static long netFromGross(long grossMinor, BigDecimal ratePercent) {
        return BigDecimal.valueOf(grossMinor).multiply(HUNDRED)
            .divide(HUNDRED.add(ratePercent), 0, RoundingMode.HALF_UP).longValueExact();
    }

    /** Brüt tutarın içindeki KDV. */
    public static long taxIncluded(long grossMinor, BigDecimal ratePercent) {
        return grossMinor - netFromGross(grossMinor, ratePercent);
    }
}
