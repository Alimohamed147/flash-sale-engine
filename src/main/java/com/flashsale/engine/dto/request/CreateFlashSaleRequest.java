package com.flashsale.engine.dto.request;

import jakarta.validation.constraints.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Payload for creating a new flash-sale event (admin-only endpoint).
 */
@Data
public class CreateFlashSaleRequest {

    @NotBlank(message = "Sale name is required")
    @Size(max = 200)
    private String name;

    @NotBlank(message = "Product code is required")
    @Size(max = 50)
    @Pattern(regexp = "^[A-Z0-9_-]+$", message = "Product code must be alphanumeric uppercase")
    private String productCode;

    @NotNull
    @DecimalMin(value = "0.01", message = "Original price must be positive")
    private BigDecimal originalPrice;

    @NotNull
    @DecimalMin(value = "0.01", message = "Sale price must be positive")
    private BigDecimal salePrice;

    @Min(value = 1, message = "Stock must be at least 1")
    private int totalStock;

    @NotNull(message = "Sale start time is required")
    @Future(message = "Sale must start in the future")
    private Instant startsAt;

    @NotNull(message = "Sale end time is required")
    private Instant endsAt;
}
