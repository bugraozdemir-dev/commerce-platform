package com.commerce.platform.shared.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** SECURE_COOKIES=true (üretim benzeri ortam) iken güvensiz yapılandırmayla açılmayı reddeder (ADR-0030). */
@Component
@ConditionalOnProperty(name = "app.security.secure-cookies", havingValue = "true")
class ProductionConfigGuard {

    private static final Logger log = LoggerFactory.getLogger(ProductionConfigGuard.class);

    ProductionConfigGuard(Environment env) {
        Set<String> ignored = Arrays.stream(env.getProperty("app.production-check.ignore", "").split(","))
            .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
        List<ProductionConfigCheck.Problem> problems = ProductionConfigCheck.evaluate(env::getProperty);

        List<ProductionConfigCheck.Problem> blocking = problems.stream()
            .filter(p -> p.level() == ProductionConfigCheck.Level.ERROR && !ignored.contains(p.id())).toList();
        problems.stream().filter(p -> !blocking.contains(p)).forEach(p -> log.warn("Üretim denetimi uyarısı [{}]: {}{}", p.id(), p.message(),
            p.level() == ProductionConfigCheck.Level.ERROR ? " (PRODUCTION_CHECK_IGNORE ile bilinçli olarak geçildi)" : ""));

        if (!blocking.isEmpty()) {
            throw new IllegalStateException("Üretim yapılandırma denetimi başarısız (" + blocking.size() + " sorun):\n"
                + blocking.stream().map(p -> " - [" + p.id() + "] " + p.message()).collect(Collectors.joining("\n"))
                + "\nBilinçli bir istisna için PRODUCTION_CHECK_IGNORE=KIMLIK1,KIMLIK2 kullanın (yalnızca deneme ortamı).");
        }
        log.info("Üretim yapılandırma denetimi geçti ({} uyarı)", problems.size());
    }
}
