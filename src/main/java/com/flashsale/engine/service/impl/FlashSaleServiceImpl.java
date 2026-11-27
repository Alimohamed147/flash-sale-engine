package com.flashsale.engine.service.impl;

import com.flashsale.engine.cache.StockCacheService;
import com.flashsale.engine.domain.enums.SaleStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.dto.request.CreateFlashSaleRequest;
import com.flashsale.engine.dto.response.FlashSaleResponse;
import com.flashsale.engine.repository.FlashSaleRepository;
import com.flashsale.engine.service.FlashSaleService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Manages the lifecycle of flash-sale events, including creation, status transitions,
 * and cache synchronisation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlashSaleServiceImpl implements FlashSaleService {

    private final FlashSaleRepository flashSaleRepository;
    private final StockCacheService   stockCacheService;

    @Override
    @Transactional
    public FlashSaleResponse createSale(CreateFlashSaleRequest request) {
        validateSaleTimes(request);

        FlashSale sale = FlashSale.builder()
                .name(request.getName())
                .productCode(request.getProductCode())
                .originalPrice(request.getOriginalPrice())
                .salePrice(request.getSalePrice())
                .totalStock(request.getTotalStock())
                .reservedStock(0)
                .status(SaleStatus.SCHEDULED)
                .startsAt(request.getStartsAt())
                .endsAt(request.getEndsAt())
                .build();

        sale = flashSaleRepository.save(sale);
        log.info("Flash sale created: id={}, code={}, stock={}", sale.getId(), sale.getProductCode(), sale.getTotalStock());

        // Pre-warm the cache with the full stock count
        stockCacheService.updateCachedStock(sale.getId(), sale.getTotalStock());
        return toResponse(sale);
    }

    @Override
    @Transactional(readOnly = true)
    public FlashSaleResponse getSale(Long saleId) {
        return flashSaleRepository.findById(saleId)
                .map(this::toResponse)
                .orElseThrow(() -> new EntityNotFoundException("Flash sale not found: " + saleId));
    }

    @Override
    @Transactional(readOnly = true)
    public FlashSaleResponse getSaleByProductCode(String productCode) {
        return flashSaleRepository.findByProductCode(productCode)
                .map(this::toResponse)
                .orElseThrow(() -> new EntityNotFoundException("Flash sale not found for product: " + productCode));
    }

    @Override
    @Transactional(readOnly = true)
    public List<FlashSaleResponse> getActiveSales() {
        return flashSaleRepository.findByStatus(SaleStatus.ACTIVE)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public FlashSaleResponse updateSaleStatus(Long saleId, String newStatus) {
        FlashSale sale = flashSaleRepository.findById(saleId)
                .orElseThrow(() -> new EntityNotFoundException("Flash sale not found: " + saleId));

        SaleStatus status = SaleStatus.valueOf(newStatus.toUpperCase());
        sale.setStatus(status);
        sale = flashSaleRepository.save(sale);

        if (status == SaleStatus.ENDED || status == SaleStatus.SOLD_OUT) {
            stockCacheService.evictStock(saleId);
        }

        log.info("Flash sale status updated: id={}, newStatus={}", saleId, status);
        return toResponse(sale);
    }

    // ── Mapping & validation helpers ──────────────────────────────────────────

    private FlashSaleResponse toResponse(FlashSale sale) {
        int discount = sale.getOriginalPrice().compareTo(java.math.BigDecimal.ZERO) > 0
                ? (int) (sale.getOriginalPrice().subtract(sale.getSalePrice())
                             .divide(sale.getOriginalPrice(), 4, java.math.RoundingMode.HALF_UP)
                             .multiply(java.math.BigDecimal.valueOf(100))
                             .doubleValue())
                : 0;

        return FlashSaleResponse.builder()
                .id(sale.getId())
                .name(sale.getName())
                .productCode(sale.getProductCode())
                .originalPrice(sale.getOriginalPrice())
                .salePrice(sale.getSalePrice())
                .totalStock(sale.getTotalStock())
                .reservedStock(sale.getReservedStock())
                .availableStock(sale.availableStock())
                .status(sale.getStatus())
                .startsAt(sale.getStartsAt())
                .endsAt(sale.getEndsAt())
                .createdAt(sale.getCreatedAt())
                .discountPercent(discount)
                .build();
    }

    private void validateSaleTimes(CreateFlashSaleRequest request) {
        if (!request.getEndsAt().isAfter(request.getStartsAt())) {
            throw new IllegalArgumentException("Sale end time must be after start time.");
        }
        if (request.getSalePrice().compareTo(request.getOriginalPrice()) >= 0) {
            throw new IllegalArgumentException("Sale price must be less than original price.");
        }
    }
}
