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
 * Cluster-wide limiter: key "rl:{key}:{minute}" is INCRemented in Redis; the first increment sets a TTL
 * so old windows disappear by themselves. If Redis is down we FAIL OPEN (allow the request) - a rate
 * limiter must never take the whole site down. (Choose fail-closed for security-critical limits.)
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
