package com.kulvriksha.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String jwtSecret,
        int jwtTtlDays,
        boolean cookieSecure,
        String clientIpHeader,
        String adminEmails,
        String adminPhones,
        Google google,
        String defaultRegion,
        Storage storage,
        Otp otp,
        Sms sms,
        Seed seed) {

    /** clientId blank = Google sign-in off. */
    public record Google(String clientId, String jwksUri) {}

    public record Otp(boolean devMode, String pepper, int ttlSeconds, int maxAttempts,
                      int resendSeconds, int maxPerHour, int maxPerIpHour) {}

    public record Sms(String provider, String msg91AuthKey, String msg91TemplateId,
                      String twilioAccountSid, String twilioAuthToken, String twilioFrom) {}

    /** provider: s3 (any S3-compatible service) or local (disk, development only). */
    public record Storage(String provider, String localDir, String s3Endpoint, String s3Region, String s3Bucket,
                          String s3AccessKeyId, String s3SecretAccessKey) {}

    public record Seed(boolean demo, String ownerPhone, String ownerName) {}

    public boolean googleLogin() {
        return !google.clientId().isBlank();
    }

    public boolean phoneLogin() {
        return !"none".equals(sms.provider());
    }

    public List<String> adminPhoneList() {
        return list(adminPhones);
    }

    public List<String> adminEmailList() {
        return list(adminEmails).stream().map(e -> e.toLowerCase(Locale.ROOT)).toList();
    }

    private static List<String> list(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
