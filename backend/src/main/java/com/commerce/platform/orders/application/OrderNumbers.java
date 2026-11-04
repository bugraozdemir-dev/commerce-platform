package com.commerce.platform.orders.application;

import java.util.regex.Pattern;

/** Sipariş numarası: "SP-2026-000123". Sayı veritabanı sayacından gelir. */
public final class OrderNumbers {

    private static final Pattern VALID = Pattern.compile("^[A-Z]{2,5}-\\d{4}-\\d{6,}$");
    private static final Pattern PREFIX = Pattern.compile("^[A-Z]{2,5}$");

    private OrderNumbers() {}

    public static String format(String prefix, int year, long sequence) {
        if (!PREFIX.matcher(prefix).matches()) {
            throw new IllegalArgumentException("Sipariş numarası öneki 2-5 büyük harf olmalı: " + prefix);
        }
        if (sequence < 1) {
            throw new IllegalArgumentException("Sıra numarası pozitif olmalı");
        }
        return prefix + "-" + year + "-" + String.format("%06d", sequence);
    }

    public static boolean isValid(String number) {
        return number != null && VALID.matcher(number).matches();
    }
}
