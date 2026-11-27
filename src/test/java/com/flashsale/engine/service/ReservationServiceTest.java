package com.flashsale.engine.service;

import com.flashsale.engine.cache.StockCacheService;
import com.flashsale.engine.domain.enums.OrderStatus;
import com.flashsale.engine.domain.enums.SaleStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.domain.model.Order;
import com.flashsale.engine.dto.request.PurchaseRequest;
import com.flashsale.engine.dto.response.PurchaseResponse;
import com.flashsale.engine.exception.OutOfStockException;
import com.flashsale.engine.exception.SaleNotActiveException;
import com.flashsale.engine.repository.FlashSaleRepository;
import com.flashsale.engine.repository.IdempotencyRecordRepository;
import com.flashsale.engine.repository.OrderRepository;
import com.flashsale.engine.service.impl.ReservationServiceImpl;
import com.flashsale.engine.worker.OrderFulfillmentWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ReservationServiceImpl}.
 *
 * <p>All dependencies are mocked (Mockito). These tests focus on the business
 * logic decision tree inside the reservation pipeline without requiring a
 * running database or cache.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ReservationService — Unit Tests")
class ReservationServiceTest {

    @Mock private FlashSaleRepository         flashSaleRepository;
    @Mock private OrderRepository             orderRepository;
    @Mock private IdempotencyRecordRepository idempotencyRecordRepository;
    @Mock private StockCacheService           stockCacheService;
    @Mock private OrderFulfillmentWorker      orderFulfillmentWorker;
    @Mock private ObjectMapper                objectMapper;

    @InjectMocks
    private ReservationServiceImpl reservationService;

    private FlashSale   activeSale;
    private PurchaseRequest purchaseRequest;

    @BeforeEach
    void setUp() {
        activeSale = FlashSale.builder()
                .id(1L)
                .name("Test Sale")
                .productCode("TEST-001")
                .originalPrice(BigDecimal.valueOf(500))
                .salePrice(BigDecimal.valueOf(150))
                .totalStock(100)
                .reservedStock(0)
                .status(SaleStatus.ACTIVE)
                .startsAt(Instant.now().minusSeconds(3600))
                .endsAt(Instant.now().plusSeconds(3600))
                .version(0L)
                .build();

        purchaseRequest = new PurchaseRequest();
        purchaseRequest.setIdempotencyKey(UUID.randomUUID().toString());
        purchaseRequest.setCustomerId("customer-42");
        purchaseRequest.setQuantity(1);
    }

    // ── Happy path ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Should successfully reserve stock and return 202 response")
    void reserve_happyPath_returnsAcceptedResponse() {
        // Arrange
        when(idempotencyRecordRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(idempotencyRecordRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stockCacheService.tryDecrementCachedStock(1L, 1)).thenReturn(true);
        when(flashSaleRepository.findById(1L)).thenReturn(Optional.of(activeSale));
        when(flashSaleRepository.atomicDecrementStock(eq(1L), eq(1), any())).thenReturn(1);

        Order savedOrder = Order.builder()
                .id(UUID.randomUUID())
                .idempotencyKey(purchaseRequest.getIdempotencyKey())
                .customerId("customer-42")
                .flashSale(activeSale)
                .quantity(1)
                .unitPrice(BigDecimal.valueOf(150))
                .status(OrderStatus.PENDING)
                .build();
        when(orderRepository.save(any())).thenReturn(savedOrder);
        when(orderFulfillmentWorker.processAsync(any())).thenReturn(CompletableFuture.completedFuture(null));

        // Act
        PurchaseResponse response = reservationService.reserve(1L, purchaseRequest);

        // Assert
        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(response.isDuplicate()).isFalse();
        assertThat(response.getQuantity()).isEqualTo(1);
        verify(flashSaleRepository).atomicDecrementStock(eq(1L), eq(1), any());
        verify(orderFulfillmentWorker).processAsync(any());
    }

    // ── Out-of-stock ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Should throw OutOfStockException when cache pre-screen fails")
    void reserve_cacheReportsSoldOut_throwsOutOfStockException() {
        // Arrange
        when(idempotencyRecordRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(idempotencyRecordRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stockCacheService.tryDecrementCachedStock(1L, 1)).thenReturn(false);

        // Act & Assert
        assertThatThrownBy(() -> reservationService.reserve(1L, purchaseRequest))
                .isInstanceOf(OutOfStockException.class);

        verify(flashSaleRepository, never()).atomicDecrementStock(any(), anyInt(), any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should throw OutOfStockException when atomic SQL decrement finds no stock")
    void reserve_atomicDecrementFindsNoStock_throwsOutOfStockException() {
        // Arrange
        when(idempotencyRecordRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(idempotencyRecordRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stockCacheService.tryDecrementCachedStock(1L, 1)).thenReturn(true); // cache passed
        when(flashSaleRepository.findById(1L)).thenReturn(Optional.of(activeSale));
        when(flashSaleRepository.atomicDecrementStock(eq(1L), eq(1), any())).thenReturn(0); // but DB says no

        // Act & Assert
        assertThatThrownBy(() -> reservationService.reserve(1L, purchaseRequest))
                .isInstanceOf(OutOfStockException.class);

        verify(stockCacheService).evictStock(1L); // cache must be invalidated
        verify(orderRepository, never()).save(any());
    }

    // ── Inactive sale ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Should throw SaleNotActiveException for a ENDED sale")
    void reserve_saleEnded_throwsSaleNotActiveException() {
        // Arrange
        activeSale.setStatus(SaleStatus.ENDED);
        when(idempotencyRecordRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(idempotencyRecordRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stockCacheService.tryDecrementCachedStock(1L, 1)).thenReturn(true);
        when(flashSaleRepository.findById(1L)).thenReturn(Optional.of(activeSale));

        // Act & Assert
        assertThatThrownBy(() -> reservationService.reserve(1L, purchaseRequest))
                .isInstanceOf(SaleNotActiveException.class)
                .hasMessageContaining("ENDED");
    }
}
