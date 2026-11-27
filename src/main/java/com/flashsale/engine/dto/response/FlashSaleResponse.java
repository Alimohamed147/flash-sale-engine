package com.flashsale.engine.dto.response;

import com.flashsale.engine.domain.enums.SaleStatus;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * HTTP response payload for a flash-sale query or creation.
 */
@Data
@Builder
public class FlashSaleResponse {

    private Long id;
    private String name;
    private String productCode;
    private BigDecimal originalPrice;
    private BigDecimal salePrice;
    private int totalStock;
    private int reservedStock;
    private int availableStock;
    private SaleStatus status;
    private Instant startsAt;
    private Instant endsAt;
    private Instant createdAt;

    /** Discount percentage, computed server-side for display. */
    private int discountPercent;
}
