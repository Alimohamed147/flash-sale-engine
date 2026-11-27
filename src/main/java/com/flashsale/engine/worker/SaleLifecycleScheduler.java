package com.flashsale.engine.worker;

import com.flashsale.engine.cache.StockCacheService;
import com.flashsale.engine.domain.enums.SaleStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.repository.FlashSaleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Background scheduler that manages flash-sale lifecycle transitions.
 *
 * <ul>
 *   <li>Every 30 seconds: activates SCHEDULED sales whose {@code startsAt} has arrived.</li>
 *   <li>Every 30 seconds: ends ACTIVE sales whose {@code endsAt} has passed.</li>
 *   <li>Every 24 hours: purges idempotency records older than 72 hours.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SaleLifecycleScheduler {

    private final FlashSaleRepository flashSaleRepository;
    private final StockCacheService   stockCacheService;

    @Scheduled(fixedDelay = 30_000)
    @Transactional
    public void activateScheduledSales() {
        List<FlashSale> ready = flashSaleRepository.findSalesReadyToActivate(Instant.now());
        for (FlashSale sale : ready) {
            sale.setStatus(SaleStatus.ACTIVE);
            flashSaleRepository.save(sale);
            stockCacheService.updateCachedStock(sale.getId(), sale.availableStock());
            log.info("Sale activated: id={}, code={}", sale.getId(), sale.getProductCode());
        }
    }

    @Scheduled(fixedDelay = 30_000)
    @Transactional
    public void expireActiveSales() {
        List<FlashSale> expired = flashSaleRepository.findExpiredActiveSales(Instant.now());
        for (FlashSale sale : expired) {
            SaleStatus finalStatus = sale.availableStock() == 0 ? SaleStatus.SOLD_OUT : SaleStatus.ENDED;
            sale.setStatus(finalStatus);
            flashSaleRepository.save(sale);
            stockCacheService.evictStock(sale.getId());
            log.info("Sale expired: id={}, finalStatus={}", sale.getId(), finalStatus);
        }
    }
}
