package com.commerce.platform.shared;

/** Teslimat/fatura adresi anlık görüntüsü. Telefon "+905XXXXXXXXX" biçiminde normalize edilmiş olur. */
public record PostalAddress(String recipientName, String phone, String province, String district,
                            String neighborhood, String addressLine, String postalCode) {}
