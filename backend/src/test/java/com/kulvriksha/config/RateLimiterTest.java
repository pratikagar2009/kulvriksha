package com.kulvriksha.config;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static com.kulvriksha.config.RateLimitFilter.Limit.*;
import static com.kulvriksha.config.RateLimitFilter.limitFor;
import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterTest {
    @Test
    void blocksAfterTheLimitUntilTheWindowEnds() {
        AtomicLong now = new AtomicLong(1_000);
        RateLimiter limiter = new RateLimiter(now::get);
        Duration minute = Duration.ofMinutes(1);
        for (int i = 0; i < 3; i++) assertThat(limiter.hit("a", 3, minute)).isZero();
        now.addAndGet(20_000);
        assertThat(limiter.hit("a", 3, minute)).isEqualTo(40);
        assertThat(limiter.hit("b", 3, minute)).isZero();
        now.addAndGet(40_000);
        assertThat(limiter.hit("a", 3, minute)).isZero();
        now.addAndGet(60_000);
        limiter.forgetFinished();
        assertThat(limiter.size()).isZero();
    }

    @Test
    void eachKindOfRequestHasItsOwnLimit() {
        assertThat(limitFor("GET", "/api/persons/5/avatar")).isEqualTo(PICTURE);
        assertThat(limitFor("GET", "/api/photos/5/file")).isEqualTo(PICTURE);
        assertThat(limitFor("POST", "/api/persons/5/avatar")).isEqualTo(UPLOAD);
        assertThat(limitFor("POST", "/api/persons/5/photos")).isEqualTo(UPLOAD);
        assertThat(limitFor("POST", "/api/persons/5/relatives")).isEqualTo(CONTACT);
        assertThat(limitFor("PUT", "/api/persons/5")).isEqualTo(CONTACT);
        assertThat(limitFor("GET", "/api/persons/5/photos")).isEqualTo(GENERAL);
        assertThat(limitFor("GET", "/api/tree")).isEqualTo(GENERAL);
    }
}
