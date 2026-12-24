package com.kulvriksha.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionCheckTest {

    private static MockEnvironment good() {
        return new MockEnvironment()
                .withProperty("app.jwt-secret", "a".repeat(40)).withProperty("app.otp.pepper", "b".repeat(40))
                .withProperty("spring.datasource.url", "jdbc:postgresql://db/app")
                .withProperty("spring.datasource.username", "u").withProperty("spring.datasource.password", "p")
                .withProperty("app.admin-emails", "me@example.com")
                .withProperty("app.google.client-id", "x.apps.googleusercontent.com")
                .withProperty("app.sms.provider", "msg91")
                .withProperty("app.sms.msg91-auth-key", "k").withProperty("app.sms.msg91-template-id", "t")
                .withProperty("app.storage.provider", "s3").withProperty("app.storage.s3-endpoint", "https://s3.example")
                .withProperty("app.storage.s3-region", "r").withProperty("app.storage.s3-bucket", "b")
                .withProperty("app.storage.s3-access-key-id", "i").withProperty("app.storage.s3-secret-access-key", "s");
    }

    @Test
    void acceptsRealSettings() {
        assertThat(ProductionCheck.problems(good())).isEmpty();
    }

    @Test
    void googleOnlyNeedsNoSmsSettingsButNeedsAClientId() {
        MockEnvironment env = good().withProperty("app.sms.provider", "none").withProperty("app.otp.pepper", "");
        assertThat(ProductionCheck.problems(env)).isEmpty();
        assertThat(ProductionCheck.problems(env.withProperty("app.google.client-id", ""))).hasSize(1);
    }

    @Test
    void reportsEverythingMissingAtOnce() {
        assertThat(String.join(" ", ProductionCheck.problems(new MockEnvironment())))
                .contains("APP_JWT_SECRET", "APP_OTP_PEPPER", "DB_URL", "APP_ADMIN_EMAILS", "APP_SMS_PROVIDER", "APP_STORAGE_PROVIDER");
    }

    @Test
    void refusesWeakSharedOrPlaceholderSecrets() {
        assertThat(ProductionCheck.problems(good().withProperty("app.jwt-secret", "short"))).hasSize(1);
        assertThat(ProductionCheck.problems(good().withProperty("app.jwt-secret", "b".repeat(40)))).hasSize(1);
        assertThat(ProductionCheck.problems(good()
                .withProperty("app.jwt-secret", "dev-only-jwt-secret-visible-in-the-public-code"))).hasSize(1);
    }

    @Test
    void refusesHalfConfiguredSmsAndOnScreenCodes() {
        assertThat(ProductionCheck.problems(good().withProperty("app.sms.msg91-auth-key", ""))).hasSize(1);
        assertThat(ProductionCheck.problems(good().withProperty("app.otp.dev-mode", "true"))).hasSize(1);
    }
}
