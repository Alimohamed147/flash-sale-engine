package com.flashsale.engine.service;

import com.flashsale.engine.cache.StockCacheService;
import com.flashsale.engine.domain.enums.SaleStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.dto.response.SaleAuditReport;
import com.flashsale.engine.repository.FlashSaleRepository;
import com.flashsale.engine.repository.OrderRepository;
import com.flashsale.engine.service.impl.AuditServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import com.flashsale.engine.domain.enums.OrderStatus;

/**
 * Unit tests for {@link AuditServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AuditService — Unit Tests")
class AuditServiceTest {

    @Mock private FlashSaleRepository flashSaleRepository;
    @Mock private OrderRepository     orderRepository;

    @InjectMocks
    private AuditServiceImpl auditService;

    @Test
    @DisplayName("Should report inventoryBalanced=true when reservedStock + available == total")
    void generateReport_balancedInventory_reportsPass() {
        // Arrange: 100 total, 100 reserved (all sold), 0 available
        FlashSale sale = FlashSale.builder()
                .id(1L)
                .productCode("TEST-001")
                .totalStock(100)
                .reservedStock(100)
                .status(SaleStatus.SOLD_OUT)
                .originalPrice(BigDecimal.valueOf(500))
                .salePrice(BigDecimal.valueOf(150))
                .startsAt(Instant.now().minusSeconds(7200))
                .endsAt(Instant.now().minusSeconds(3600))
                .version(1L)
                .build();

        when(flashSaleRepository.findById(1L)).thenReturn(Optional.of(sale));
        when(orderRepository.countByFlashSaleIdAndStatusIn(eq(1L), any())).thenReturn(100L, 0L, 0L);

        // Act
        SaleAuditReport report = auditService.generateReport(1L);

        // Assert
        assertThat(report.isInventoryBalanced()).isTrue();
        assertThat(report.inventoryVerdict()).contains("PASS");
        assertThat(report.getAvailableStock()).isZero();
        assertThat(report.getReservedStock()).isEqualTo(100);
    }
}
