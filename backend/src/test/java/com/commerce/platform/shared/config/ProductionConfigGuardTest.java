package com.commerce.platform.shared.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionConfigGuardTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(ProductionConfigGuard.class);

    @Test
    void doesNothingOutsideProductionLikeEnvironments() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(ProductionConfigGuard.class);
        });
        runner.withPropertyValues("app.security.secure-cookies=false").run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void refusesToStartWithInsecureDefaultsAndListsEveryProblem() {
        runner.withPropertyValues("app.security.secure-cookies=true", "spring.datasource.password=commerce").run(context -> {
            assertThat(context).hasFailed();

            Throwable failure = context.getStartupFailure();

            StringBuilder messageBuilder = new StringBuilder();

            while (failure != null) {
                if (failure.getMessage() != null) {
                    messageBuilder.append(failure.getMessage()).append(" ");
                }
                failure = failure.getCause();
            }

            String message = messageBuilder.toString();

            assertThat(message)
                .contains("RATE_LIMIT")
                .contains("DB_PASSWORD")
                .contains("PUBLIC_URL")
                .contains("MAIL_HOST")
                .doesNotContain("=commerce");
        });
    }

    @Test
    void deliberateExceptionsDowngradeOnlyTheNamedErrors() {
        String ignoreAll = "RATE_LIMIT,RATE_LIMIT_PROXY,DB_PASSWORD,STORAGE_CREDENTIALS,SANDBOX_PAYMENT_SECRET,SANDBOX_SHIPPING_SECRET,"
            + "PUBLIC_URL,ADMIN_URL,RETURN_URL,MAIL_HOST,MAIL_FROM,LEGAL_PLACEHOLDER,SWAGGER";
        runner.withPropertyValues("app.security.secure-cookies=true", "app.production-check.ignore=" + ignoreAll)
            .run(context -> assertThat(context).hasNotFailed());
        runner.withPropertyValues("app.security.secure-cookies=true", "app.production-check.ignore=RATE_LIMIT")
            .run(context -> assertThat(context).hasFailed());
    }
}
