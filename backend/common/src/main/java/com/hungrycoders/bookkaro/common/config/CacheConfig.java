package com.hungrycoders.bookkaro.common.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Caching for read-heavy data (movies, cities, show listings) via {@code @Cacheable}/{@code @CacheEvict}.
 * {@code bookkaro.cache.type} selects {@code redis} (shared across instances) or {@code simple} (in-memory).
 */
@Configuration
@EnableCaching
class CacheConfig {

    @Bean
    @ConditionalOnProperty(name = "bookkaro.cache.type", havingValue = "redis")
    CacheManager redisCacheManager(RedisConnectionFactory connections,
                                   @Value("${spring.application.name}") String service) {
        // JDK serialization is the default, so cached DTOs implement Serializable.
        var defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(10))
                .prefixCacheNameWith(service + "::")   // keys are prefixed per service
                .disableCachingNullValues();
        return RedisCacheManager.builder(connections).cacheDefaults(defaults).build();
    }

    @Bean
    @ConditionalOnProperty(name = "bookkaro.cache.type", havingValue = "simple", matchIfMissing = true)
    CacheManager inMemoryCacheManager() {
        return new ConcurrentMapCacheManager();
    }

    /** The in-memory cache has no TTL, so it is cleared periodically. Redis entries expire on their own. */
    @Component
    @ConditionalOnProperty(name = "bookkaro.cache.type", havingValue = "simple", matchIfMissing = true)
    static class InMemoryCacheExpiry {

        private final CacheManager caches;

        InMemoryCacheExpiry(CacheManager caches) {
            this.caches = caches;
        }

        @Scheduled(fixedDelay = 300_000, initialDelay = 300_000)
        void clearAll() {
            caches.getCacheNames().forEach(name -> {
                var cache = caches.getCache(name);
                if (cache != null) cache.clear();
            });
        }
    }
}
