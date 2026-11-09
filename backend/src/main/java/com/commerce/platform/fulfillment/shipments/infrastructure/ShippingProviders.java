package com.commerce.platform.fulfillment.shipments.infrastructure;

import com.commerce.platform.fulfillment.shipments.domain.ShippingProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Kayıtlı kargo sağlayıcıları ve yeni gönderiler için etkin olan. Sandbox, üretim benzeri ortamda (SECURE_COOKIES=true) açılmaz. */
@Component
public class ShippingProviders {

    private final Map<String, ShippingProvider> byCode = new HashMap<>();
    private final ShippingProvider active;

    ShippingProviders(List<ShippingProvider> providers, @Value("${app.shipping.provider:sandbox}") String activeCode,
                      @Value("${app.security.secure-cookies:false}") boolean secureCookies,
                      @Value("${app.payments.allow-sandbox-with-secure-cookies:false}") boolean allowSandbox) {
        providers.forEach(p -> byCode.put(p.code(), p));
        this.active = byCode.get(activeCode);
        if (active == null) {
            throw new IllegalStateException("Kargo sağlayıcısı bulunamadı: " + activeCode + " (kayıtlı: " + byCode.keySet() + ")");
        }
        if ("sandbox".equals(activeCode) && secureCookies && !allowSandbox) {
            throw new IllegalStateException("Sandbox kargo sağlayıcısı üretim benzeri ortamda (SECURE_COOKIES=true) açılamaz.");
        }
    }

    public ShippingProvider active() {
        return active;
    }

    public Optional<ShippingProvider> byCode(String code) {
        return Optional.ofNullable(byCode.get(code));
    }
}
