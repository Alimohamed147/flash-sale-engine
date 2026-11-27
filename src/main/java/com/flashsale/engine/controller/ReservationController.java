package com.flashsale.engine.controller;

import com.flashsale.engine.dto.request.PurchaseRequest;
import com.flashsale.engine.dto.response.PurchaseResponse;
import com.flashsale.engine.service.ReservationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * REST API for the flash-sale reservation engine.
 *
 * <h3>Endpoint summary</h3>
 * <pre>
 *  POST   /api/v1/sales/{saleId}/purchase    — Reserve stock (idempotent)
 *  GET    /api/v1/orders/{orderId}            — Poll order status
 *  GET    /api/v1/orders?customerId=X        — List a customer's orders
 * </pre>
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReservationController {

    private final ReservationService reservationService;

    /**
     * Attempts to reserve stock for a customer during a flash sale.
     *
     * <p>Returns {@code 202 Accepted} immediately after the reservation is committed.
     * Background processing (payment, fulfilment) continues asynchronously.
     * Idempotent: supplying the same {@code idempotencyKey} on a retry returns the
     * original response with {@code isDuplicate=true}.
     */
    @PostMapping("/sales/{saleId}/purchase")
    public ResponseEntity<PurchaseResponse> purchase(
            @PathVariable Long saleId,
            @Valid @RequestBody PurchaseRequest request) {

        PurchaseResponse response = reservationService.reserve(saleId, request);
        HttpStatus status = response.isDuplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(response);
    }

    /**
     * Returns the current status of a previously placed order.
     * Poll this after receiving a {@code 202 Accepted} to check for CONFIRMED/FULFILLED.
     */
    @GetMapping("/orders/{orderId}")
    public ResponseEntity<PurchaseResponse> getOrder(@PathVariable UUID orderId) {
        return ResponseEntity.ok(reservationService.getOrderStatus(orderId));
    }

    /**
     * Returns a paginated list of orders for a given customer.
     */
    @GetMapping("/orders")
    public ResponseEntity<Page<PurchaseResponse>> getCustomerOrders(
            @RequestParam String customerId,
            Pageable pageable) {

        return ResponseEntity.ok(reservationService.getCustomerOrders(customerId, pageable));
    }
}
