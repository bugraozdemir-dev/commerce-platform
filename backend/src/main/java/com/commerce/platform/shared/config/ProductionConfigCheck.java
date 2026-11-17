package com.commerce.platform.shared.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Üretim yapılandırma kuralları (ADR-0030). Saf: ayarları bir işlevle okur, bu yüzden Spring olmadan test edilir. Değer döndürmez, yalnızca kimlik ve açıklama. */
final class ProductionConfigCheck {

    enum Level { ERROR, WARN }

    record Problem(String id, Level level, String message) {}

    private ProductionConfigCheck() {}

    static List<Problem> evaluate(Function<String, String> props) {
        List<Problem> out = new ArrayList<>();
        Function<String, String> v = key -> {
            String value = props.apply(key);
            return value == null ? "" : value.trim();
        };

        if (!"true".equalsIgnoreCase(v.apply("app.ratelimit.enabled"))) {
            error(out, "RATE_LIMIT", "Hız sınırı kapalı (RATE_LIMIT_ENABLED=true olmalı).");
        }
        if (!"true".equalsIgnoreCase(v.apply("app.ratelimit.trust-forwarded-for"))) {
            error(out, "RATE_LIMIT_PROXY", "Vekil arkasında tüm kullanıcılar tek adres görünür; RATE_LIMIT_TRUST_FORWARDED_FOR=true olmalı (backend portu yalnızca vekilin ağından erişilir olmalı).");
        }

        String dbPassword = v.apply("spring.datasource.password");
        if (dbPassword.isEmpty() || dbPassword.equals("commerce") || dbPassword.length() < 12) {
            error(out, "DB_PASSWORD", "Veritabanı parolası varsayılan ya da 12 karakterden kısa (DB_PASSWORD).");
        }
        for (String key : List.of("app.storage.access-key", "app.storage.secret-key")) {
            String value = v.apply(key);
            if (value.isEmpty() || value.equals("minioadmin")) {
                error(out, "STORAGE_CREDENTIALS", "Depolama kimlik bilgisi (" + key + ") boş ya da varsayılan.");
            }
        }

        String paymentProvider = orDefault(v.apply("app.payments.provider"), "sandbox");
        if ("sandbox".equals(paymentProvider)) {
            warn(out, "SANDBOX_PAYMENT_ACTIVE", "Sahte (sandbox) ödeme sağlayıcısı etkin: gerçek ödeme alınamaz.");
            if (weakSecret(v.apply("app.payments.sandbox.webhook-secret"))) {
                error(out, "SANDBOX_PAYMENT_SECRET", "Sandbox ödeme webhook gizli anahtarı varsayılan/zayıf: biri sahte 'ödeme alındı' olayı gönderebilir (SANDBOX_WEBHOOK_SECRET, en az 24 karakter).");
            }
        }
        String shippingProvider = orDefault(v.apply("app.shipping.provider"), "sandbox");
        if ("sandbox".equals(shippingProvider)) {
            warn(out, "SANDBOX_SHIPPING_ACTIVE", "Sahte (sandbox) kargo sağlayıcısı etkin.");
            if (weakSecret(v.apply("app.shipping.sandbox.webhook-secret"))) {
                error(out, "SANDBOX_SHIPPING_SECRET", "Sandbox kargo webhook gizli anahtarı varsayılan/zayıf (SANDBOX_SHIPPING_WEBHOOK_SECRET, en az 24 karakter).");
            }
        }

        publicUrl(out, "PUBLIC_URL", "app.public.base-url", "PUBLIC_BASE_URL", v);
        publicUrl(out, "ADMIN_URL", "app.public.admin-url", "ADMIN_PUBLIC_URL", v);
        publicUrl(out, "RETURN_URL", "app.payments.return-url", "PAYMENT_RETURN_URL", v);

        if (isLocal(v.apply("spring.mail.host"))) {
            error(out, "MAIL_HOST", "E-posta sunucusu boş ya da yerel (MAIL_HOST).");
        }
        String from = v.apply("app.mail.from").toLowerCase(Locale.ROOT);
        if (from.isEmpty() || from.endsWith("@localhost")) {
            error(out, "MAIL_FROM", "Gönderen e-posta adresi varsayılan (MAIL_FROM).");
        }

        for (String key : List.of("app.legal.terms-version", "app.legal.marketing-version", "app.legal.distance-sales-version")) {
            if (v.apply(key).toLowerCase(Locale.ROOT).startsWith("draft")) {
                error(out, "LEGAL_PLACEHOLDER", "Hukuk metni sürümü taslak (" + key + "): onaylı metinle değiştirin.");
            }
        }

        if ("true".equalsIgnoreCase(v.apply("springdoc.api-docs.enabled"))) {
            error(out, "SWAGGER", "API dokümantasyonu üretimde kapalı olmalı.");
        }

        if (!v.apply("app.admin.bootstrap.password").isEmpty()) {
            warn(out, "BOOTSTRAP_PASSWORD_SET", "ADMIN_BOOTSTRAP_PASSWORD hâlâ tanımlı: ilk girişten sonra ortamdan kaldırın.");
        }
        if ("true".equalsIgnoreCase(v.apply("app.storage.create-bucket"))) {
            warn(out, "STORAGE_CREATE_BUCKET", "Depolama kovası otomatik oluşturuluyor; üretimde kovayı siz oluşturup erişimini kısıtlayın (STORAGE_CREATE_BUCKET=false).");
        }
        if (v.apply("app.public.store-name").equals("Mağaza")) {
            warn(out, "STORE_NAME", "Mağaza adı varsayılan (STORE_NAME).");
        }
        return out;
    }

    private static void publicUrl(List<Problem> out, String id, String key, String env, Function<String, String> v) {
        String url = v.apply(key).toLowerCase(Locale.ROOT);
        if (!url.startsWith("https://") || isLocal(url)) {
            error(out, id, key + " https ve herkese açık bir adres olmalı (" + env + ").");
        }
    }

    private static boolean isLocal(String value) {
        String s = value.toLowerCase(Locale.ROOT);
        return s.isEmpty() || s.contains("localhost") || s.contains("127.0.0.1") || s.contains("0.0.0.0") || s.contains("[::1]");
    }

    private static boolean weakSecret(String value) {
        return value.isEmpty() || value.toLowerCase(Locale.ROOT).contains("change-me") || value.length() < 24;
    }

    private static String orDefault(String value, String fallback) {
        return value.isEmpty() ? fallback : value;
    }

    private static void error(List<Problem> out, String id, String message) {
        out.add(new Problem(id, Level.ERROR, message));
    }

    private static void warn(List<Problem> out, String id, String message) {
        out.add(new Problem(id, Level.WARN, message));
    }
}
