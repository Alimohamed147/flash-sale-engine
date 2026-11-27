package com.flashsale.engine.service;

import com.flashsale.engine.cache.StockCacheService;
import com.flashsale.engine.domain.enums.SaleStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.dto.request.CreateFlashSaleRequest;
import com.flashsale.engine.dto.response.FlashSaleResponse;
import com.flashsale.engine.repository.FlashSaleRepository;
import com.flashsale.engine.service.impl.FlashSaleServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link FlashSaleServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FlashSaleService — Unit Tests")
class FlashSaleServiceTest {

    @Mock private FlashSaleRepository flashSaleRepository;
    @Mock private StockCacheService   stockCacheService;

    @InjectMocks
    private FlashSaleServiceImpl flashSaleService;

    @Test
    @DisplayName("Should create a sale with SCHEDULED status and pre-warm cache")
    void createSale_validRequest_returnsSaleWithScheduledStatus() {
        // Arrange
        CreateFlashSaleRequest request = buildRequest();
        FlashSale saved = buildSale(request);
        when(flashSaleRepository.save(any())).thenReturn(saved);

        // Act
        FlashSaleResponse response = flashSaleService.createSale(request);

        // Assert
        assertThat(response.getStatus()).isEqualTo(SaleStatus.SCHEDULED);
        assertThat(response.getAvailableStock()).isEqualTo(100);
        assertThat(response.getDiscountPercent()).isEqualTo(70); // (499.99-149.99)/499.99 ~ 70%
        verify(stockCacheService).updateCachedStock(any(), eq(100));
    }

    @Test
    @DisplayName("Should reject sale creation when end time is before start time")
    void createSale_invalidDates_throwsIllegalArgumentException() {
        CreateFlashSaleRequest request = buildRequest();
        request.setEndsAt(request.getStartsAt().minusSeconds(1)); // end before start

        assertThatThrownBy(() -> flashSaleService.createSale(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("end time");
    }

    @Test
    @DisplayName("Should reject sale creation when sale price >= original price")
    void createSale_salePriceNotDiscounted_throwsIllegalArgumentException() {
        CreateFlashSaleRequest request = buildRequest();
        request.setSalePrice(request.getOriginalPrice()); // same price, no discount

        assertThatThrownBy(() -> flashSaleService.createSale(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("less than original");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private CreateFlashSaleRequest buildRequest() {
        CreateFlashSaleRequest r = new CreateFlashSaleRequest();
        r.setName("PS5 Drop");
        r.setProductCode("PS5-TEST");
        r.setOriginalPrice(BigDecimal.valueOf(499.99));
        r.setSalePrice(BigDecimal.valueOf(149.99));
        r.setTotalStock(100);
        r.setStartsAt(Instant.now().plusSeconds(3600));
        r.setEndsAt(Instant.now().plusSeconds(7200));
        return r;
    }

    private FlashSale buildSale(CreateFlashSaleRequest r) {
        return FlashSale.builder()
                .id(1L)
                .name(r.getName())
                .productCode(r.getProductCode())
                .originalPrice(r.getOriginalPrice())
                .salePrice(r.getSalePrice())
                .totalStock(r.getTotalStock())
                .reservedStock(0)
                .status(SaleStatus.SCHEDULED)
                .startsAt(r.getStartsAt())
                .endsAt(r.getEndsAt())
                .version(0L)
                .build();
    }
}
