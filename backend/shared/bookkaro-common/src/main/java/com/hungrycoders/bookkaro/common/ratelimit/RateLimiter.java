package com.hungrycoders.bookkaro.common.ratelimit;

/**
 * Fixed-window rate limiting: at most {@code perMinute} calls per key per minute.
 * Throws {@code BookKaroException(RATE_LIMITED)} (HTTP 429) when exceeded.
 *
 * <p>Two implementations (Strategy):
 * <ul>
 *   <li>{@link InMemoryRateLimiter} - counters in this JVM (fine for ONE instance)</li>
 *   <li>{@link RedisRateLimiter} - counters in Redis, shared by ALL instances (INCR + EXPIRE)</li>
 * </ul>
 */
public interface RateLimiter {

    void check(String key, int perMinute);
}
