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
 * <b>Cache-Aside</b> pattern for read-heavy data (movies, cities, show listings).
 *
 * <p>Movie listings are read thousands of times per write. Services annotate read methods with
 * {@code @Cacheable} and writes with {@code @CacheEvict}. The cache backend is a config switch:
 * {@code bookkaro.cache.type=redis} (shared by all app instances) or {@code simple} (in-memory).
 */
@Configuration
@EnableCaching
class CacheConfig {

    @Bean
    @ConditionalOnProperty(name = "bookkaro.cache.type", havingValue = "redis")
    CacheManager redisCacheManager(RedisConnectionFactory connections,
                                   @Value("${spring.application.name}") String service) {
        // Default value serializer = JDK serialization, so cached DTO records implement Serializable.
        var defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofMinutes(10))
                .prefixCacheNameWith(service + "::")   // one Redis, but every service has its own keys
                .disableCachingNullValues();
        return RedisCacheManager.builder(connections).cacheDefaults(defaults).build();
    }

    @Bean
    @ConditionalOnProperty(name = "bookkaro.cache.type", havingValue = "simple", matchIfMissing = true)
    CacheManager inMemoryCacheManager() {
        return new ConcurrentMapCacheManager();
    }

    /** The simple in-memory cache has no TTL, so we clear it every few minutes (Redis entries expire on their own). */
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
