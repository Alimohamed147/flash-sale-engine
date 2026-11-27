package com.flashsale.engine.service.impl;

import com.flashsale.engine.cache.StockCacheService;
import com.flashsale.engine.domain.enums.OrderStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.domain.model.IdempotencyRecord;
import com.flashsale.engine.domain.model.IdempotencyRecord.ProcessingState;
import com.flashsale.engine.domain.model.Order;
import com.flashsale.engine.dto.request.PurchaseRequest;
import com.flashsale.engine.dto.response.PurchaseResponse;
import com.flashsale.engine.exception.IdempotencyConflictException;
import com.flashsale.engine.exception.OutOfStockException;
import com.flashsale.engine.exception.SaleNotActiveException;
import com.flashsale.engine.repository.FlashSaleRepository;
import com.flashsale.engine.repository.IdempotencyRecordRepository;
import com.flashsale.engine.repository.OrderRepository;
import com.flashsale.engine.service.ReservationService;
import com.flashsale.engine.worker.OrderFulfillmentWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Core reservation engine implementation.
 *
 * <h2>Concurrency design</h2>
 * <p>The reservation pipeline has three stages, each addressing a different failure mode:
 *
 * <ol>
 *   <li><strong>Cache pre-screen (lock-free)</strong> — {@link StockCacheService} performs
 *       a lock-free speculative decrement. Requests for a visibly sold-out item are rejected
 *       in &lt;1 ms without touching the database.</li>
 *
 *   <li><strong>Idempotency check</strong> — Before any database write, the engine looks up
 *       the client's {@code idempotencyKey}. If a completed record exists, the saved response
 *       is replayed. If an in-flight {@code PROCESSING} record exists, a 409 Conflict is
 *       returned to trigger a client retry.</li>
 *
 *   <li><strong>Atomic SQL decrement</strong> — A single UPDATE with an inline stock check
 *       ({@link FlashSaleRepository#atomicDecrementStock}) is the final authoritative gate.
 *       It is wrapped in a {@code READ_COMMITTED} transaction. If two threads pass the cache
 *       layer simultaneously, only one UPDATE will succeed; the other sees 0 rows updated
 *       and receives an {@link OutOfStockException}.</li>
 * </ol>
 *
 * <h2>Async handoff</h2>
 * <p>Once the reservation is committed, the order is passed to
 * {@link OrderFulfillmentWorker} via Spring's {@code @Async} thread pool.
 * The HTTP response ({@code 202 Accepted}) is returned <em>before</em> the
 * worker completes payment and fulfilment processing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationServiceImpl implements ReservationService {

    private final FlashSaleRepository  flashSaleRepository;
    private final OrderRepository      orderRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final StockCacheService    stockCacheService;
    private final OrderFulfillmentWorker orderFulfillmentWorker;
    private final ObjectMapper         objectMapper;

    // ── Public API ────────────────────────────────────────────────────────────

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PurchaseResponse reserve(Long saleId, PurchaseRequest request) {
        log.info("Reservation attempt: saleId={}, customerId={}, qty={}, idempotencyKey={}",
                saleId, request.getCustomerId(), request.getQuantity(), request.getIdempotencyKey());

        // Stage 1 — Idempotency guard (before any expensive operation)
        PurchaseResponse idempotentReplay = checkIdempotency(request.getIdempotencyKey());
        if (idempotentReplay != null) {
            log.info("Idempotent replay for key={}", request.getIdempotencyKey());
            return idempotentReplay;
        }

        // Mark the key as PROCESSING before the reservation to handle in-flight duplicates
        IdempotencyRecord processingRecord = markProcessing(request.getIdempotencyKey());

        try {
            // Stage 2 — Cache pre-screen (lock-free, sub-millisecond)
            if (!stockCacheService.tryDecrementCachedStock(saleId, request.getQuantity())) {
                markFailed(processingRecord);
                throw new OutOfStockException(saleId);
            }

            // Stage 3 — Validate sale is open
            FlashSale sale = flashSaleRepository.findById(saleId)
                    .orElseThrow(() -> new EntityNotFoundException("Flash sale not found: " + saleId));

            if (!sale.isOpen()) {
                stockCacheService.evictStock(saleId); // force cache refresh
                markFailed(processingRecord);
                throw new SaleNotActiveException(saleId, sale.getStatus().name());
            }

            // Stage 4 — Atomic SQL stock decrement (single UPDATE with inline guard)
            int rowsUpdated = flashSaleRepository.atomicDecrementStock(saleId, request.getQuantity(), Instant.now());
            if (rowsUpdated == 0) {
                stockCacheService.evictStock(saleId); // our cache was stale — force refresh
                markFailed(processingRecord);
                throw new OutOfStockException("No units available after atomic check for sale " + saleId);
            }

            // Stage 5 — Persist the order
            Order order = buildOrder(request, sale);
            order = orderRepository.save(order);

            PurchaseResponse response = toResponse(order, false);

            // Stage 6 — Mark idempotency record COMPLETED and store response snapshot
            markCompleted(processingRecord, response);

            // Stage 7 — Async hand-off (non-blocking)
            orderFulfillmentWorker.processAsync(order.getId());

            log.info("Reservation successful: orderId={}", order.getId());
            return response;

        } catch (OutOfStockException | SaleNotActiveException e) {
            // Cache correction already done inside the branches above; re-throw cleanly
            throw e;
        } catch (Exception e) {
            markFailed(processingRecord);
            // Restore cached stock since we did a speculative decrement
            stockCacheService.evictStock(saleId);
            log.error("Reservation failed for saleId={}, key={}", saleId, request.getIdempotencyKey(), e);
            throw e;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PurchaseResponse getOrderStatus(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new EntityNotFoundException("Order not found: " + orderId));
        return toResponse(order, false);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PurchaseResponse> getCustomerOrders(String customerId, Pageable pageable) {
        return orderRepository.findByCustomerId(customerId, pageable)
                .map(o -> toResponse(o, false));
    }

    // ── Idempotency helpers ───────────────────────────────────────────────────

    /**
     * Checks whether a completed or in-flight record exists for this key.
     *
     * @return a replayed {@link PurchaseResponse} if the key was already completed,
     *         or {@code null} if this is a fresh request.
     * @throws IdempotencyConflictException if the key is currently being processed
     */
    private PurchaseResponse checkIdempotency(String key) {
        return idempotencyRecordRepository.findByIdempotencyKey(key).map(record -> {
            if (record.getState() == ProcessingState.PROCESSING) {
                throw new IdempotencyConflictException(key);
            }
            if (record.getState() == ProcessingState.COMPLETED) {
                try {
                    PurchaseResponse replayed = objectMapper.readValue(record.getResponseBody(), PurchaseResponse.class);
                    replayed.setDuplicate(true);
                    return replayed;
                } catch (Exception e) {
                    log.error("Failed to deserialize idempotency record for key={}", key, e);
                    return null;
                }
            }
            return null; // FAILED — allow retry
        }).orElse(null);
    }

    private IdempotencyRecord markProcessing(String key) {
        IdempotencyRecord record = IdempotencyRecord.builder()
                .idempotencyKey(key)
                .state(ProcessingState.PROCESSING)
                .build();
        return idempotencyRecordRepository.save(record);
    }

    private void markCompleted(IdempotencyRecord record, PurchaseResponse response) {
        try {
            record.setState(ProcessingState.COMPLETED);
            record.setResponseBody(objectMapper.writeValueAsString(response));
            record.setHttpStatus(202);
            idempotencyRecordRepository.save(record);
        } catch (Exception e) {
            log.warn("Could not persist idempotency record for key={}; response not cached", record.getIdempotencyKey(), e);
        }
    }

    private void markFailed(IdempotencyRecord record) {
        record.setState(ProcessingState.FAILED);
        idempotencyRecordRepository.save(record);
    }

    // ── Mapping helpers ───────────────────────────────────────────────────────

    private Order buildOrder(PurchaseRequest request, FlashSale sale) {
        return Order.builder()
                .idempotencyKey(request.getIdempotencyKey())
                .customerId(request.getCustomerId())
                .flashSale(sale)
                .quantity(request.getQuantity())
                .unitPrice(sale.getSalePrice())
                .status(OrderStatus.PENDING)
                .build();
    }

    private PurchaseResponse toResponse(Order order, boolean isDuplicate) {
        return PurchaseResponse.builder()
                .orderId(order.getId())
                .idempotencyKey(order.getIdempotencyKey())
                .customerId(order.getCustomerId())
                .flashSaleId(order.getFlashSale().getId())
                .productCode(order.getFlashSale().getProductCode())
                .quantity(order.getQuantity())
                .unitPrice(order.getUnitPrice())
                .totalAmount(order.totalAmount())
                .status(order.getStatus())
                .reservedAt(order.getCreatedAt())
                .isDuplicate(isDuplicate)
                .build();
    }
}
