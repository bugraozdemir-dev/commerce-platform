package com.commerce.platform.shared;

import java.text.NumberFormat;
import java.util.Locale;

/** E-posta ve metinlerde tutar gösterimi: 19990 -> "199,90 TL". Yalnızca gösterim içindir, hesap için kullanılmaz. */
public final class MoneyFormat {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");

    private MoneyFormat() {}

    public static String formatMinor(long minor, String currency) {
        long abs = Math.abs(minor);
        String integer = NumberFormat.getIntegerInstance(TR).format(abs / 100);
        String symbol = "TRY".equals(currency) ? "TL" : currency;
        return (minor < 0 ? "-" : "") + integer + "," + String.format("%02d", abs % 100) + " " + symbol;
    }
}
