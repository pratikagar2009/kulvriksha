package com.kulvriksha.auth;

import com.kulvriksha.common.ApiException;
import com.kulvriksha.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class OtpService {
    private final OtpCodeRepository repo;
    private final SmsSender sms;
    private final PhoneService phones;
    private final AppProperties props;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Deque<Instant>> ipHits = new ConcurrentHashMap<>();

    public record RequestResult(String phone, String devCode) {}

    @Transactional
    public RequestResult request(String rawPhone, String ip) {
        String phone = phones.normalize(rawPhone);
        var cfg = props.otp();
        Instant now = Instant.now();
        checkIp(ip, now, cfg.maxPerIpHour());
        repo.findFirstByPhoneOrderByCreatedAtDesc(phone).ifPresent(last -> {
            long wait = cfg.resendSeconds() - Duration.between(last.getCreatedAt(), now).toSeconds();
            if (wait > 0) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "WAIT",
                    "Please wait " + wait + "s before requesting another code");
        });
        if (repo.countByPhoneAndCreatedAtAfter(phone, now.minus(Duration.ofHours(1))) >= cfg.maxPerHour())
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LIMIT", "Too many codes requested. Try again in an hour.");

        String code = "%06d".formatted(random.nextInt(1_000_000));
        OtpCode o = new OtpCode();
        o.setPhone(phone);
        o.setCodeHash(hash(phone, code));
        o.setExpiresAt(now.plusSeconds(cfg.ttlSeconds()));
        o.setIp(ip);
        repo.save(o);
        sms.sendOtp(phone, code);
        return new RequestResult(phone, cfg.devMode() ? code : null);
    }

    /** Returns the verified E.164 phone. Failed attempts are persisted (no rollback on ApiException). */
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = ApiException.class)
    public String verify(String rawPhone, String code) {
        String phone = phones.normalize(rawPhone);
        OtpCode o = repo.findFirstByPhoneAndConsumedFalseOrderByCreatedAtDesc(phone)
                .orElseThrow(() -> ApiException.badRequest("Please request a new code"));
        if (Instant.now().isAfter(o.getExpiresAt())) throw ApiException.badRequest("This code has expired. Request a new one.");
        if (o.getAttempts() >= props.otp().maxAttempts())
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LOCKED", "Too many wrong attempts. Request a new code.");
        o.setAttempts(o.getAttempts() + 1);
        String given = code == null ? "" : code.trim();
        boolean ok = MessageDigest.isEqual(o.getCodeHash().getBytes(StandardCharsets.UTF_8),
                hash(phone, given).getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            repo.save(o);
            throw ApiException.badRequest("Incorrect code");
        }
        o.setConsumed(true);
        repo.save(o);
        return phone;
    }

    private void checkIp(String ip, Instant now, int max) {
        if (ip == null) return;
        Deque<Instant> q = ipHits.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst().isBefore(now.minus(Duration.ofHours(1)))) q.pollFirst();
            if (q.size() >= max) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "LIMIT", "Too many requests from your network");
            q.addLast(now);
        }
    }

    String hash(String phone, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.otp().pepper().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((phone + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void cleanup() {
        int n = repo.deleteOlderThan(Instant.now().minus(Duration.ofDays(1)));
        ipHits.clear();
        log.info("Cleaned {} old OTP codes", n);
    }
}
