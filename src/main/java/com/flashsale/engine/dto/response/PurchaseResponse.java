package com.flashsale.engine.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.flashsale.engine.domain.enums.OrderStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * HTTP response payload for a successful (or idempotent-duplicate) purchase request.
 * Returned with HTTP {@code 202 Accepted} to signal asynchronous processing.
 */
@Data
@Builder
public class PurchaseResponse {

    private UUID orderId;
    private String idempotencyKey;
    private String customerId;
    private Long flashSaleId;
    private String productCode;
    private int quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    private OrderStatus status;
    private Instant reservedAt;

    /** {@code true} when this response was replayed from an idempotency cache. */
    @JsonProperty("isDuplicate")
    private boolean isDuplicate;
}
