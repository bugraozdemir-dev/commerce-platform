package com.commerce.platform.shared;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** İsteğin istemci adresi (istek dışı çağrılarda null). Sipariş/rıza kanıtı için. Proxy arkasında doğru adres için forward-headers ayarı gerekir (ADR-0008). */
public final class RequestIp {

    private RequestIp() {}

    public static String current() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes s
            ? s.getRequest().getRemoteAddr() : null;
    }
}
