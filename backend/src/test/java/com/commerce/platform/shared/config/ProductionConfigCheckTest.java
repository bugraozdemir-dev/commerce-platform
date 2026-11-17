package com.commerce.platform.shared.config;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionConfigCheckTest {

    private static Map<String, String> good() {
        Map<String, String> m = new HashMap<>();
        m.put("app.ratelimit.enabled", "true");
        m.put("app.ratelimit.trust-forwarded-for", "true");
        m.put("spring.datasource.password", "Gercek-Db-Parolasi-2026");
        m.put("app.storage.access-key", "AKIAGERCEKANAHTAR1");
        m.put("app.storage.secret-key", "gercek-gizli-anahtar-degeri-123");
        m.put("app.payments.provider", "gercek");
        m.put("app.shipping.provider", "gercek");
        m.put("app.public.base-url", "https://magaza.example.com");
        m.put("app.public.admin-url", "https://yonetim.example.com");
        m.put("app.payments.return-url", "https://magaza.example.com/odeme/sonuc");
        m.put("spring.mail.host", "smtp.example.com");
        m.put("app.mail.from", "no-reply@magaza.example.com");
        m.put("app.legal.terms-version", "2026-01");
        m.put("app.legal.marketing-version", "2026-01");
        m.put("app.legal.distance-sales-version", "2026-01");
        m.put("springdoc.api-docs.enabled", "false");
        m.put("app.public.store-name", "Acme Mağaza");
        return m;
    }

    private static List<String> errorIds(Map<String, String> props) {
        return ProductionConfigCheck.evaluate(props::get).stream().filter(p -> p.level() == ProductionConfigCheck.Level.ERROR)
            .map(ProductionConfigCheck.Problem::id).toList();
    }

    @Test
    void aProperConfigurationHasNoProblemsAtAll() {
        assertThat(ProductionConfigCheck.evaluate(good()::get)).isEmpty();
    }

    @Test
    void theShippedDefaultsAreAllRejected() {
        Map<String, String> defaults = new HashMap<>();
        defaults.put("app.ratelimit.enabled", "false");
        defaults.put("app.ratelimit.trust-forwarded-for", "false");
        defaults.put("spring.datasource.password", "commerce");
        defaults.put("app.storage.access-key", "minioadmin");
        defaults.put("app.storage.secret-key", "minioadmin");
        defaults.put("app.payments.provider", "sandbox");
        defaults.put("app.payments.sandbox.webhook-secret", "sandbox-webhook-secret-change-me");
        defaults.put("app.shipping.provider", "sandbox");
        defaults.put("app.shipping.sandbox.webhook-secret", "sandbox-shipping-secret-change-me");
        defaults.put("app.public.base-url", "http://localhost:3000");
        defaults.put("app.public.admin-url", "http://localhost:3001");
        defaults.put("app.payments.return-url", "http://localhost:3000/odeme/sonuc");
        defaults.put("spring.mail.host", "localhost");
        defaults.put("app.mail.from", "no-reply@localhost");
        defaults.put("app.legal.terms-version", "draft-1");
        defaults.put("app.legal.marketing-version", "draft-1");
        defaults.put("app.legal.distance-sales-version", "draft-1");
        defaults.put("springdoc.api-docs.enabled", "true");

        assertThat(errorIds(defaults)).contains("RATE_LIMIT", "RATE_LIMIT_PROXY", "DB_PASSWORD", "STORAGE_CREDENTIALS", "SANDBOX_PAYMENT_SECRET",
            "SANDBOX_SHIPPING_SECRET", "PUBLIC_URL", "ADMIN_URL", "RETURN_URL", "MAIL_HOST", "MAIL_FROM", "LEGAL_PLACEHOLDER", "SWAGGER");
    }

    @Test
    void sandboxProvidersAreAcceptedOnlyWithStrongWebhookSecretsAndStillWarn() {
        Map<String, String> m = good();
        m.put("app.payments.provider", "sandbox");
        m.put("app.shipping.provider", "sandbox");
        assertThat(errorIds(m)).contains("SANDBOX_PAYMENT_SECRET", "SANDBOX_SHIPPING_SECRET");

        m.put("app.payments.sandbox.webhook-secret", "uzun-ve-rastgele-bir-gizli-anahtar-1");
        m.put("app.shipping.sandbox.webhook-secret", "uzun-ve-rastgele-bir-gizli-anahtar-2");
        assertThat(errorIds(m)).isEmpty();
        assertThat(ProductionConfigCheck.evaluate(m::get)).extracting(ProductionConfigCheck.Problem::id)
            .contains("SANDBOX_PAYMENT_ACTIVE", "SANDBOX_SHIPPING_ACTIVE");
    }

    @Test
    void anUnsetProviderCountsAsSandboxAndEachWeakValueIsCaughtOnItsOwn() {
        Map<String, String> m = good();
        m.remove("app.payments.provider");
        assertThat(errorIds(m)).contains("SANDBOX_PAYMENT_SECRET");

        m = good();
        m.put("app.public.base-url", "http://magaza.example.com");   // https değil
        m.put("spring.datasource.password", "kisa");
        m.put("app.storage.secret-key", "");
        assertThat(errorIds(m)).containsExactlyInAnyOrder("PUBLIC_URL", "DB_PASSWORD", "STORAGE_CREDENTIALS");
    }

    @Test
    void warningsDoNotBlockButAreReported() {
        Map<String, String> m = good();
        m.put("app.admin.bootstrap.password", "ilk-parola-123456");
        m.put("app.storage.create-bucket", "true");
        m.put("app.public.store-name", "Mağaza");
        assertThat(errorIds(m)).isEmpty();
        assertThat(ProductionConfigCheck.evaluate(m::get)).extracting(ProductionConfigCheck.Problem::id)
            .containsExactlyInAnyOrder("BOOTSTRAP_PASSWORD_SET", "STORAGE_CREATE_BUCKET", "STORE_NAME");
    }

    @Test
    void problemsNeverCarrySecretValues() {
        Map<String, String> m = good();
        m.put("spring.datasource.password", "kisa-gizli-parola");
        m.put("app.storage.secret-key", "minioadmin");
        m.put("app.admin.bootstrap.password", "cok-gizli-bootstrap-parola");
        String text = ProductionConfigCheck.evaluate(m::get).toString();
        assertThat(text).doesNotContain("kisa-gizli-parola").doesNotContain("cok-gizli-bootstrap-parola");
    }
}
