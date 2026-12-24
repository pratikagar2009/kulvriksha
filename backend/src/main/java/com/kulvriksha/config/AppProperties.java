package com.kulvriksha.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String jwtSecret,
        int jwtTtlDays,
        boolean cookieSecure,
        String adminPhones,
        String defaultRegion,
        String storageDir,
        Otp otp,
        Sms sms,
        Seed seed) {

    public record Otp(boolean devMode, String pepper, int ttlSeconds, int maxAttempts,
                      int resendSeconds, int maxPerHour, int maxPerIpHour) {}

    public record Sms(String provider, String msg91AuthKey, String msg91TemplateId,
                      String twilioAccountSid, String twilioAuthToken, String twilioFrom) {}

    public record Seed(boolean demo, String ownerPhone, String ownerName) {}

    public List<String> adminPhoneList() {
        if (adminPhones == null || adminPhones.isBlank()) return List.of();
        return Arrays.stream(adminPhones.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
