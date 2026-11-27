package com.flashsale.engine.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * Caffeine-backed in-memory cache configuration.
 *
 * <h3>Cache design</h3>
 * <ul>
 *   <li><strong>stockCache</strong> — per-sale available-stock counter.
 *       TTL of 10 minutes prevents stale reads after a sale ends.
 *       Max 500 entries covers concurrent flash sales on a large platform.</li>
 * </ul>
 *
 * <p>Caffeine uses a Window-TinyLFU eviction policy, giving near-optimal
 * hit rates with minimal memory overhead.
 */
@Configuration
public class CacheConfig {

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager("stockCache");
        manager.setCaffeine(
            Caffeine.newBuilder()
                    .maximumSize(500)
                    .expireAfterWrite(10, TimeUnit.MINUTES)
                    .recordStats() // exposes cache hit/miss via Actuator
        );
        return manager;
    }
}
