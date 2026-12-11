package com.hungrycoders.bookkaro.common.ratelimit;

import com.hungrycoders.bookkaro.common.error.BookKaroException;
import com.hungrycoders.bookkaro.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;

/**
 * Redis-backed limiter using INCR on "rl:{key}:{minute}", with a TTL set on the first increment.
 * Fails open when Redis is unavailable.
 */
@Component
@ConditionalOnProperty(name = "bookkaro.cache.type", havingValue = "redis")
class RedisRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);

    private final StringRedisTemplate redis;
    private final Clock clock;

    RedisRateLimiter(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    @Override
    public void check(String key, int perMinute) {
        String redisKey = "rl:" + key + ":" + (clock.millis() / 60_000);
        Long count;
        try {
            count = redis.opsForValue().increment(redisKey);
            if (count != null && count == 1) redis.expire(redisKey, Duration.ofSeconds(70));
        } catch (RuntimeException redisDown) {
            log.warn("Rate limiter unavailable ({}), allowing request", redisDown.getClass().getSimpleName());
            return;
        }
        if (count != null && count > perMinute) {
            throw new BookKaroException(ErrorCode.RATE_LIMITED, "Too many requests. Please wait a minute.");
        }
    }
}
