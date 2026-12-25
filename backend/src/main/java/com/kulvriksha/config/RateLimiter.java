package com.kulvriksha.config;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Counts requests per key in fixed windows. Held in memory, which is enough while the app runs as one instance. */
@Component
public class RateLimiter {
    private record Window(long endsAt, int count) {}

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    public RateLimiter() {
        this(System::currentTimeMillis);
    }

    RateLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    /** Returns 0 if the request may go ahead, otherwise the seconds to wait. */
    public long hit(String key, int max, Duration per) {
        long now = clock.getAsLong();
        Window w = windows.compute(key, (k, old) -> old == null || old.endsAt() <= now
                ? new Window(now + per.toMillis(), 1)
                : new Window(old.endsAt(), Math.min(old.count(), max) + 1));
        return w.count() <= max ? 0 : Math.max(1, (w.endsAt() - now + 999) / 1000);
    }

    @Scheduled(fixedDelay = 60_000)
    void forgetFinished() {
        long now = clock.getAsLong();
        windows.values().removeIf(w -> w.endsAt() <= now);
    }

    int size() {
        return windows.size();
    }
}
