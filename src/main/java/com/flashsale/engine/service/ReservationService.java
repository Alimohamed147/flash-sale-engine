package com.flashsale.engine.service;

import com.flashsale.engine.dto.request.PurchaseRequest;
import com.flashsale.engine.dto.response.PurchaseResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Core reservation engine — the heart of the flash-sale system.
 *
 * <p>Implementations must guarantee:
 * <ol>
 *   <li>Zero overselling regardless of concurrent callers</li>
 *   <li>Idempotent behaviour on duplicate {@code idempotencyKey} values</li>
 *   <li>Immediate response with {@code 202 Accepted} (no blocking on async processing)</li>
 * </ol>
 */
public interface ReservationService {

    /**
     * Attempts to reserve stock for a customer purchase during a flash sale.
     *
     * @param saleId  the target flash sale
     * @param request purchase details including the client-generated idempotency key
     * @return reservation confirmation (or idempotent replay of a previous response)
     */
    PurchaseResponse reserve(Long saleId, PurchaseRequest request);

    PurchaseResponse getOrderStatus(UUID orderId);

    Page<PurchaseResponse> getCustomerOrders(String customerId, Pageable pageable);
}
