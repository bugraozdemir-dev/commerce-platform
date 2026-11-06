package com.commerce.platform.checkout.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Müşteri: savedAddressId YA DA shippingAddress (ikisi birden/hiçbiri geçersiz); e-posta hesaptan alınır.
 * Misafir: email + shippingAddress zorunlu. billingAddress verilmezse teslimat adresiyle aynıdır.
 * shippingMethodCode verilmezse varsayılan bayraklı, yoksa en ucuz yöntem seçilir.
 * couponCode verilirse geçerli olmalıdır (INVALID ise 409 COUPON_INVALID).
 * distanceSalesAccepted=true ve güncel distanceSalesVersion (GET /api/v1/checkout/terms) ZORUNLUDUR: Ön Bilgilendirme Formu ve
 * Mesafeli Satış Sözleşmesi onayı; sürüm, zaman ve IP kanıt olarak saklanır.
 */
public record CreateSessionRequest(
    @Size(max = 30) String shippingMethodCode,
    @Email @Size(max = 254) @Pattern(regexp = "^[!-~]+$", message = "E-posta adresi yalnızca ASCII karakter içermeli") String email,
    UUID savedAddressId,
    @Valid AddressInput shippingAddress,
    @Valid AddressInput billingAddress,
    @Size(max = 40) String couponCode,
    boolean distanceSalesAccepted,
    @Size(max = 50) String distanceSalesVersion) {}
