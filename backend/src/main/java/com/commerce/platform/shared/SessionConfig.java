package com.commerce.platform.shared;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Oturum çerezinin adı isteğin yoluna göre seçilir (ADR-0007, ADR-0011):
 * /api/v1/admin/** -> ADMIN_SESSION, diğer her yol -> CUSTOMER_SESSION.
 * Bir taraf diğerinin çerezini hiç okumaz; böylece müşteri çerezi admin yetkisi taşıyamaz.
 */
@Configuration
class SessionConfig {

    @Bean
    CookieSerializer cookieSerializer(@Value("${app.security.secure-cookies:false}") boolean secureCookies) {
        return new PathBasedCookieSerializer(secureCookies);
    }

    static final class PathBasedCookieSerializer implements CookieSerializer {

        private static final String ADMIN_PREFIX = "/api/v1/admin/";
        // Spring Session kimlikleri UUID'dir. Başka biçimdeki değerler (eski/bozuk/saldırgan çerezler)
        // veritabanına gitmeden elenir; aksi hâlde sorgu hatası 500'e yol açar.
        private static final Pattern SESSION_ID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
        private final DefaultCookieSerializer admin;
        private final DefaultCookieSerializer customer;

        PathBasedCookieSerializer(boolean secure) {
            this.admin = build("ADMIN_SESSION", secure);
            this.customer = build("CUSTOMER_SESSION", secure);
        }

        private static DefaultCookieSerializer build(String name, boolean secure) {
            DefaultCookieSerializer s = new DefaultCookieSerializer();
            s.setCookieName(name);
            s.setCookiePath("/");
            s.setUseHttpOnlyCookie(true);
            s.setUseSecureCookie(secure);   // TLS proxy arkasında isSecure() güvenilmez; açıkça ayarlanır
            s.setSameSite("Lax");
            return s;
        }

        private CookieSerializer pick(HttpServletRequest request) {
            return request.getRequestURI().startsWith(ADMIN_PREFIX) ? admin : customer;
        }

        @Override
        public void writeCookieValue(CookieValue cookieValue) {
            pick(cookieValue.getRequest()).writeCookieValue(cookieValue);
        }

        @Override
        public List<String> readCookieValues(HttpServletRequest request) {
            return pick(request).readCookieValues(request).stream()
                .filter(v -> SESSION_ID.matcher(v).matches())
                .toList();
        }
    }
}
