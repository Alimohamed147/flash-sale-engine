package com.flashsale.engine.dto.request;

import jakarta.validation.constraints.*;
import lombok.Data;

/**
 * Payload submitted by a customer to reserve stock in a flash sale.
 *
 * <h3>Idempotency Key</h3>
 * <p>The client <strong>must</strong> generate a UUID v4 and store it locally before
 * sending this request. If the response is lost (network timeout, app crash), the client
 * retries with the <em>same</em> key. The engine detects the duplicate and returns the
 * original response without re-executing the reservation.
 */
@Data
public class PurchaseRequest {

    /**
     * Client-generated UUID v4 — must be unique per purchase attempt.
     * Retries of the <em>same purchase</em> must reuse the <em>same key</em>.
     */
    @NotBlank(message = "Idempotency key is required")
    @Pattern(
        regexp = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
        message = "Idempotency key must be a valid UUID v4"
    )
    private String idempotencyKey;

    @NotBlank(message = "Customer ID is required")
    private String customerId;

    @Min(value = 1, message = "Quantity must be at least 1")
    @Max(value = 10, message = "Maximum 10 units per transaction")
    private int quantity;
}
