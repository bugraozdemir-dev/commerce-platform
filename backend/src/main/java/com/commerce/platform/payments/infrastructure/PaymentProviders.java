package com.commerce.platform.payments.infrastructure;

import com.commerce.platform.payments.domain.PaymentProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Kayıtlı sağlayıcılar ve yeni ödemeler için etkin olan. Webhook'lar kayıtlı her sağlayıcıdan kabul edilir. */
@Component
public class PaymentProviders {

    private final Map<String, PaymentProvider> byCode = new HashMap<>();
    private final PaymentProvider active;

    PaymentProviders(List<PaymentProvider> providers,
                     @Value("${app.payments.provider:sandbox}") String activeCode,
                     @Value("${app.security.secure-cookies:false}") boolean secureCookies,
                     @Value("${app.payments.allow-sandbox-with-secure-cookies:false}") boolean allowSandboxWithSecureCookies) {
        providers.forEach(p -> byCode.put(p.code(), p));
        this.active = byCode.get(activeCode);
        if (active == null) {
            throw new IllegalStateException("Ödeme sağlayıcısı bulunamadı: " + activeCode + " (kayıtlı: " + byCode.keySet() + ")");
        }
        if ("sandbox".equals(activeCode) && secureCookies && !allowSandboxWithSecureCookies) {
            throw new IllegalStateException("Sandbox ödeme sağlayıcısı üretim benzeri ortamda (SECURE_COOKIES=true) açılamaz. "
                + "Gerçek sağlayıcıyı yapılandırın ya da bilerek app.payments.allow-sandbox-with-secure-cookies=true verin.");
        }
    }

    public PaymentProvider active() {
        return active;
    }

    public Optional<PaymentProvider> byCode(String code) {
        return Optional.ofNullable(byCode.get(code));
    }
}
