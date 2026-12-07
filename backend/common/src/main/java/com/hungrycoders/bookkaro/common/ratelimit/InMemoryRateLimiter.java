package com.hungrycoders.bookkaro.common.ratelimit;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
@ConditionalOnProperty(name = "bookkaro.cache.type", havingValue = "simple", matchIfMissing = true)
class InMemoryRateLimiter implements RateLimiter {

    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    InMemoryRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void check(String key, int perMinute) {
        long minute = clock.millis() / 60_000;
        Window window = windows.compute(key, (k, w) -> w == null || w.minute != minute ? new Window(minute) : w);
        if (window.count.incrementAndGet() > perMinute) {
            throw new BookKaroException(ErrorCode.RATE_LIMITED, "Too many requests. Please wait a minute.");
        }
        if (windows.size() > 10_000) windows.entrySet().removeIf(e -> e.getValue().minute != minute);
    }

    private static final class Window {
        final long minute;
        final AtomicInteger count = new AtomicInteger();

        Window(long minute) {
            this.minute = minute;
        }
    }
}
