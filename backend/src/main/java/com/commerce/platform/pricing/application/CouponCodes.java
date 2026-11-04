package com.commerce.platform.pricing.application;

import java.util.Locale;

public final class CouponCodes {

    private CouponCodes() {}

    /** Kupon girdisini normalize eder: boşluk kırpılır, büyük harfe çevrilir. Boşsa null. */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String code = raw.trim().toUpperCase(Locale.ROOT);
        if (code.isEmpty()) {
            return null;
        }
        return code.length() > 40 ? code.substring(0, 40) : code;
    }
}
