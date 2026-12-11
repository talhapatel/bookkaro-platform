package com.hungrycoders.bookkaro.common.ratelimit;

/**
 * Fixed-window rate limit: at most {@code perMinute} calls per key per minute, otherwise
 * {@code BookKaroException(RATE_LIMITED)} (HTTP 429).
 * <ul>
 *   <li>{@link InMemoryRateLimiter}: per instance</li>
 *   <li>{@link RedisRateLimiter}: shared across instances</li>
 * </ul>
 */
public interface RateLimiter {

    void check(String key, int perMinute);
}
