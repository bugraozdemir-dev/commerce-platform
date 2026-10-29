package com.commerce.platform.catalog.domain;

import java.text.Normalizer;
import java.util.Locale;

public final class BrandNames {
    private static final String FROM = "İIıÇçĞğÖöŞşÜü";
    private static final String TO = "iiiccggoossuu";
    private BrandNames() {}

    private static String fold(String input) {
        String nfc = Normalizer.normalize(input.trim(), Normalizer.Form.NFC);
        StringBuilder sb = new StringBuilder(nfc.length());
        for (char c : nfc.toCharArray()) {
            int i = FROM.indexOf(c);
            sb.append(i >= 0 ? TO.charAt(i) : c);
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }
    /** Benzersizlik anahtarı: "Mavi", "MAVİ", "mavı", "M a v i!" hepsi "mavi". */
    public static String normalize(String name) {
        return fold(name).replaceAll("[^a-z0-9]", "");
    }

    /** Adres için: "Çiçek Şirketi & Ürünleri" -> "cicek-sirketi-urunleri". */
    public static String slug(String name) {
        return fold(name).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    }
}
