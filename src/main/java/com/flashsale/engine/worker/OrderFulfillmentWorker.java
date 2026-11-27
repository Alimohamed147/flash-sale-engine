package com.flashsale.engine.worker;

import com.flashsale.engine.domain.enums.OrderStatus;
import com.flashsale.engine.domain.model.Order;
import com.flashsale.engine.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Asynchronous order fulfilment worker.
 *
 * <h3>Why async?</h3>
 * <p>Synchronous payment processing, email dispatch, and shipping-label generation can
 * take 2–10 seconds. Under flash-sale load (thousands of concurrent purchases), making
 * the HTTP response wait for these steps would exhaust the web-server thread pool and
 * cause cascading {@code HTTP 503} failures.
 *
 * <h3>How it works</h3>
 * <ol>
 *   <li>The {@link com.flashsale.engine.service.impl.ReservationServiceImpl} commits the
 *       database reservation and immediately calls {@link #processAsync(UUID)}.</li>
 *   <li>Spring's task executor picks up the work on a dedicated thread from the pool
 *       configured in {@link com.flashsale.engine.config.AsyncConfig}.</li>
 *   <li>The HTTP response ({@code 202 Accepted}) is returned to the customer
 *       <em>before</em> this method starts executing.</li>
 * </ol>
 *
 * <h3>Simulated steps</h3>
 * <p>In this implementation, payment and shipping are simulated with a small delay.
 * A real integration would call a payment gateway (Stripe/Braintree) and a
 * fulfilment API (ShipStation/EasyPost).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderFulfillmentWorker {

    private final OrderRepository orderRepository;

    /**
     * Processes an order asynchronously on the {@code orderProcessingPool} thread pool.
     *
     * @param orderId the UUID of the order to process
     * @return a {@link CompletableFuture} that completes when processing finishes
     */
    @Async("orderProcessingPool")
    @Transactional
    public CompletableFuture<Void> processAsync(UUID orderId) {
        log.info("[Worker] Starting fulfilment for orderId={}", orderId);

        try {
            Order order = orderRepository.findById(orderId)
                    .orElseThrow(() -> new IllegalStateException("Order disappeared: " + orderId));

            if (order.isTerminal()) {
                log.warn("[Worker] Order {} is already in terminal state {}; skipping", orderId, order.getStatus());
                return CompletableFuture.completedFuture(null);
            }

            // Step 1: Simulate payment gateway call (~200 ms in production)
            String paymentRef = simulatePaymentProcessing(order);
            order.setPaymentReference(paymentRef);
            order.setStatus(OrderStatus.CONFIRMED);
            orderRepository.save(order);
            log.info("[Worker] Payment confirmed for orderId={}, ref={}", orderId, paymentRef);

            // Step 2: Simulate shipping dispatch (~100 ms in production)
            simulateShippingDispatch(order);
            order.setStatus(OrderStatus.FULFILLED);
            orderRepository.save(order);
            log.info("[Worker] Order fulfilled: orderId={}", orderId);

        } catch (Exception e) {
            log.error("[Worker] Fulfilment failed for orderId={}", orderId, e);
            orderRepository.findById(orderId).ifPresent(order -> {
                order.setStatus(OrderStatus.CANCELLED);
                orderRepository.save(order);
            });
        }

        return CompletableFuture.completedFuture(null);
    }

    // ── Simulation stubs (replace with real gateway calls) ───────────────────

    /**
     * Simulates a payment gateway call.
     * In a real system: Stripe Charge API, idempotent charge with the order's idempotency key.
     */
    private String simulatePaymentProcessing(Order order) {
        // Simulate a lightweight processing delay
        try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return "PAY-" + order.getId().toString().substring(0, 8).toUpperCase();
    }

    /**
     * Simulates a shipping-label generation call.
     * In a real system: ShipStation or EasyPost label creation API.
     */
    private void simulateShippingDispatch(Order order) {
        try { Thread.sleep(20); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        log.debug("[Worker] Shipping label generated for orderId={}", order.getId());
    }
}
