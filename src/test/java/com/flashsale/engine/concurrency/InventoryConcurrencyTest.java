package com.flashsale.engine.concurrency;

import com.flashsale.engine.domain.enums.SaleStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.dto.request.PurchaseRequest;
import com.flashsale.engine.dto.response.PurchaseResponse;
import com.flashsale.engine.exception.OutOfStockException;
import com.flashsale.engine.exception.SaleNotActiveException;
import com.flashsale.engine.repository.FlashSaleRepository;
import com.flashsale.engine.repository.OrderRepository;
import com.flashsale.engine.service.ReservationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrency stress test for the reservation engine.
 *
 * <h3>What this tests</h3>
 * <p>Simulates N concurrent threads all attempting to buy from a flash sale with
 * a small stock (e.g. 50 units, 200 threads). The key assertion is:
 * <pre>
 *   successfulReservations == Math.min(THREAD_COUNT, STOCK)
 * </pre>
 * proving zero overselling. Any result &gt; STOCK means inventory leaked.
 *
 * <p>This runs with the H2 test profile (no Docker required).
 * Integration tests with real PostgreSQL are in {@link ConcurrencyIntegrationTest}.
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Concurrency Stress Test — Zero Overselling Guarantee")
class InventoryConcurrencyTest {

    private static final int STOCK        = 50;
    private static final int THREAD_COUNT = 200;

    @Autowired private ReservationService    reservationService;
    @Autowired private FlashSaleRepository   flashSaleRepository;
    @Autowired private OrderRepository       orderRepository;

    private Long saleId;

    @BeforeEach
    void setUpSale() {
        FlashSale sale = FlashSale.builder()
                .name("Stress Test Sale")
                .productCode("STRESS-" + UUID.randomUUID().toString().substring(0, 8))
                .originalPrice(BigDecimal.valueOf(500))
                .salePrice(BigDecimal.valueOf(100))
                .totalStock(STOCK)
                .reservedStock(0)
                .status(SaleStatus.ACTIVE)
                .startsAt(Instant.now().minusSeconds(60))
                .endsAt(Instant.now().plusSeconds(3600))
                .version(0L)
                .build();
        saleId = flashSaleRepository.save(sale).getId();
    }

    @Test
    @DisplayName("Should never oversell when " + THREAD_COUNT + " threads race for " + STOCK + " units")
    void concurrentReservations_neverOversellStock() throws InterruptedException {
        ExecutorService pool    = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch  ready   = new CountDownLatch(THREAD_COUNT);
        CountDownLatch  start   = new CountDownLatch(1);
        AtomicInteger   success = new AtomicInteger(0);
        AtomicInteger   failed  = new AtomicInteger(0);
        List<String>    errors  = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < THREAD_COUNT; i++) {
            final int threadId = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(); // all threads start simultaneously

                    PurchaseRequest request = new PurchaseRequest();
                    request.setIdempotencyKey(UUID.randomUUID().toString());
                    request.setCustomerId("stress-customer-" + threadId);
                    request.setQuantity(1);

                    PurchaseResponse response = reservationService.reserve(saleId, request);
                    if (response != null) success.incrementAndGet();

                } catch (OutOfStockException | SaleNotActiveException e) {
                    failed.incrementAndGet(); // expected rejections
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    errors.add("Thread " + threadId + ": " + e.getMessage());
                }
            });
        }

        ready.await();   // wait for all threads to be ready
        start.countDown(); // fire!
        pool.shutdown();
        pool.awaitTermination(60, TimeUnit.SECONDS);

        // ── Assertions ────────────────────────────────────────────────────────
        assertThat(errors).as("Unexpected exceptions during stress test").isEmpty();
        assertThat(success.get())
                .as("Successful reservations must equal stock (no overselling, no underselling)")
                .isEqualTo(STOCK);
        assertThat(success.get() + failed.get())
                .as("Every thread must have either succeeded or been correctly rejected")
                .isEqualTo(THREAD_COUNT);

        // Verify database reflects correct state
        FlashSale finalSale = flashSaleRepository.findById(saleId).orElseThrow();
        assertThat(finalSale.getReservedStock())
                .as("Database reservedStock must equal successful reservations")
                .isEqualTo(STOCK);
        assertThat(finalSale.availableStock())
                .as("Available stock must be zero after all units sold")
                .isEqualTo(0);

        System.out.printf("""
                %n═══ Concurrency Test Results ═══
                Threads:      %d
                Stock:        %d
                Successful:   %d ✅
                Rejected:     %d ✅
                Errors:       %d %s%n
                """,
                THREAD_COUNT, STOCK, success.get(), failed.get(), errors.size(),
                errors.isEmpty() ? "✅" : "❌");
    }

    @Test
    @DisplayName("Idempotency: same key from 10 concurrent threads creates exactly 1 order")
    void idempotencyKey_sameKeyFromManyThreads_createsExactlyOneOrder() throws InterruptedException {
        String sharedKey = UUID.randomUUID().toString();
        int    attempts  = 10;

        ExecutorService pool    = Executors.newFixedThreadPool(attempts);
        CountDownLatch  ready   = new CountDownLatch(attempts);
        CountDownLatch  start   = new CountDownLatch(1);
        AtomicInteger   success = new AtomicInteger(0);

        for (int i = 0; i < attempts; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    PurchaseRequest request = new PurchaseRequest();
                    request.setIdempotencyKey(sharedKey);
                    request.setCustomerId("idem-customer");
                    request.setQuantity(1);
                    reservationService.reserve(saleId, request);
                    success.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception ignored) {
                    // Conflicts and duplicates are acceptable
                }
            });
        }

        ready.await();
        start.countDown();
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);

        long ordersWithKey = orderRepository.findByIdempotencyKey(sharedKey).stream().count();
        assertThat(ordersWithKey)
                .as("Exactly one order must exist for the shared idempotency key")
                .isEqualTo(1);
    }
}
