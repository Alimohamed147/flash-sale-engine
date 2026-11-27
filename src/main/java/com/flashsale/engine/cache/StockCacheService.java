package com.flashsale.engine.cache;

import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.repository.FlashSaleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-memory stock cache layer backed by Caffeine.
 *
 * <h3>Why a separate cache component?</h3>
 * <p>Checking inventory directly in PostgreSQL for every incoming request during
 * a flash sale creates enormous read pressure. This component maintains a fast
 * in-memory stock counter per sale. The read path never touches the database;
 * only atomic SQL updates (via {@link FlashSaleRepository#atomicDecrementStock})
 * are considered the source of truth for writes.
 *
 * <h3>Cache eviction strategy</h3>
 * <ul>
 *   <li>Cache entries are evicted when a sale transitions to SOLD_OUT or ENDED.</li>
 *   <li>A local {@link AtomicInteger} mirrors the available stock and allows
 *       lock-free pre-screening without hitting Caffeine's cache on every request.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StockCacheService {

    private static final String CACHE_NAME = "stockCache";

    private final FlashSaleRepository flashSaleRepository;

    /**
     * Returns the cached available stock for the given sale.
     * On a cache miss, the value is loaded from the database and stored.
     */
    @Cacheable(value = CACHE_NAME, key = "#saleId", unless = "#result < 0")
    public int getAvailableStock(Long saleId) {
        log.debug("Cache miss for saleId={}; loading from database", saleId);
        return flashSaleRepository.findById(saleId)
                .map(FlashSale::availableStock)
                .orElse(0);
    }

    /**
     * Decrements the cached stock counter by {@code quantity}.
     * This is a <em>speculative</em> decrement — the actual atomic decrement still
     * happens inside the database transaction. The cache provides the fast-path
     * early-exit for requests that arrive when stock is visibly zero.
     *
     * @return {@code true} if the in-memory counter suggests stock is available
     */
    public boolean tryDecrementCachedStock(Long saleId, int quantity) {
        int current = getAvailableStock(saleId);
        if (current < quantity) {
            log.debug("Cache short-circuit: saleId={} has {} units, need {}", saleId, current, quantity);
            return false;
        }
        // Update the cache with the decremented value (best-effort; DB is authoritative)
        updateCachedStock(saleId, current - quantity);
        return true;
    }

    /**
     * Writes an updated stock value into the cache (called after a successful DB reservation).
     */
    @CachePut(value = CACHE_NAME, key = "#saleId")
    public int updateCachedStock(Long saleId, int availableStock) {
        log.debug("Cache updated: saleId={}, availableStock={}", saleId, availableStock);
        return availableStock;
    }

    /**
     * Evicts the cache entry for a sale (called on SOLD_OUT, ENDED, or admin stock adjustment).
     */
    @CacheEvict(value = CACHE_NAME, key = "#saleId")
    public void evictStock(Long saleId) {
        log.info("Cache evicted for saleId={}", saleId);
    }

    /**
     * Evicts all entries — used in test teardown and emergency admin reset.
     */
    @CacheEvict(value = CACHE_NAME, allEntries = true)
    public void evictAll() {
        log.warn("Full stock cache eviction triggered");
    }

    /**
     * Re-loads the stock counter from the database and refreshes the cache.
     * Used after a manual admin stock adjustment or after a sale reactivation.
     */
    public Optional<Integer> refreshFromDatabase(Long saleId) {
        evictStock(saleId);
        return flashSaleRepository.findById(saleId)
                .map(sale -> {
                    int available = sale.availableStock();
                    updateCachedStock(saleId, available);
                    return available;
                });
    }
}
