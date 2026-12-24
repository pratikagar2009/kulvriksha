package com.kulvriksha.config;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Outside the "dev" profile, stops startup (before the database is touched) unless every setting is real.
 * Lists all problems at once and never prints a value.
 */
@Component
@Profile("!dev")
public class ProductionCheck implements BeanFactoryPostProcessor, EnvironmentAware {
    private Environment env;

    @Override
    public void setEnvironment(Environment env) {
        this.env = env;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {
        List<String> problems = problems(env);
        if (!problems.isEmpty())
            throw new IllegalStateException("Kulvriksha will not start until these settings are fixed:\n  - "
                    + String.join("\n  - ", problems)
                    + "\nFor local development, set SPRING_PROFILES_ACTIVE=dev instead.");
    }

    static List<String> problems(Environment env) {
        List<String> out = new ArrayList<>();
        String jwt = secret(env, out, "app.jwt-secret", "APP_JWT_SECRET");
        boolean phoneLogin = !get(env, "app.sms.provider").equals("none");
        if (phoneLogin) {
            String pepper = secret(env, out, "app.otp.pepper", "APP_OTP_PEPPER");
            if (!jwt.isBlank() && jwt.equals(pepper)) out.add("APP_JWT_SECRET and APP_OTP_PEPPER must be different");
        }
        String clientId = get(env, "app.google.client-id");
        if (clientId.isBlank() ? !phoneLogin : !clientId.endsWith(".apps.googleusercontent.com"))
            out.add("GOOGLE_CLIENT_ID must be the web client ID ending in .apps.googleusercontent.com");
        if (get(env, "app.admin-emails").isBlank() && (!phoneLogin || get(env, "app.admin-phones").isBlank()))
            out.add("APP_ADMIN_EMAILS is not set");

        if (!get(env, "spring.datasource.url").startsWith("jdbc:postgresql://"))
            out.add("DB_URL must look like jdbc:postgresql://host/database?sslmode=require");
        require(env, out, "spring.datasource.username", "DB_USER");
        require(env, out, "spring.datasource.password", "DB_PASSWORD");
        if (env.getProperty("app.otp.dev-mode", Boolean.class, false))
            out.add("app.otp.dev-mode shows login codes on screen, so it is only allowed in the dev profile");

        switch (get(env, "app.sms.provider")) {
            case "msg91" -> {
                require(env, out, "app.sms.msg91-auth-key", "MSG91_AUTH_KEY");
                require(env, out, "app.sms.msg91-template-id", "MSG91_TEMPLATE_ID");
            }
            case "twilio" -> {
                require(env, out, "app.sms.twilio-account-sid", "TWILIO_ACCOUNT_SID");
                require(env, out, "app.sms.twilio-auth-token", "TWILIO_AUTH_TOKEN");
                require(env, out, "app.sms.twilio-from", "TWILIO_FROM");
            }
            case "none" -> { } // phone sign-in off
            case "console" -> { } // a deliberate choice: codes go to the server log only
            default -> out.add("APP_SMS_PROVIDER must be none, msg91, twilio or console");
        }

        switch (get(env, "app.storage.provider")) {
            case "s3" -> {
                if (!get(env, "app.storage.s3-endpoint").matches("https?://.+"))
                    out.add("S3_ENDPOINT must be a full address starting with https://");
                require(env, out, "app.storage.s3-region", "S3_REGION");
                require(env, out, "app.storage.s3-bucket", "S3_BUCKET");
                require(env, out, "app.storage.s3-access-key-id", "S3_ACCESS_KEY_ID");
                require(env, out, "app.storage.s3-secret-access-key", "S3_SECRET_ACCESS_KEY");
            }
            case "local" -> { } // a deliberate choice: only safe on a server with a permanent disk
            default -> out.add("APP_STORAGE_PROVIDER must be s3 or local");
        }
        return out;
    }

    private static String get(Environment env, String property) {
        return env.getProperty(property, "").trim();
    }

    private static void require(Environment env, List<String> out, String property, String variable) {
        if (get(env, property).isBlank()) out.add(variable + " is not set");
    }

    private static String secret(Environment env, List<String> out, String property, String variable) {
        String v = get(env, property);
        if (v.isBlank()) out.add(variable + " is not set");
        else if (v.length() < 32) out.add(variable + " must be at least 32 characters");
        else if (v.contains("dev-only") || v.contains("change-me")) out.add(variable + " is still a placeholder value");
        return v;
    }
}
