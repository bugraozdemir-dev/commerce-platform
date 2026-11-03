package com.commerce.platform.shared;

import java.util.Optional;

/** Türkiye cep numaralarını "+905XXXXXXXXX" biçimine çevirir. */
public final class PhoneNumbers {

    private PhoneNumbers() {}

    public static Optional<String> normalize(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String s = input.replaceAll("[\\s()\\-]", "");
        if (s.startsWith("+90")) {
            s = s.substring(3);
        } else if (s.startsWith("90") && s.length() == 12) {
            s = s.substring(2);
        } else if (s.startsWith("0")) {
            s = s.substring(1);
        }
        return s.matches("^5[0-9]{9}$") ? Optional.of("+90" + s) : Optional.empty();
    }
}
