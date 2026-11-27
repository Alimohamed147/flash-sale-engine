package com.flashsale.engine.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/**
 * Post-sale audit report validating inventory accuracy and KPI compliance.
 */
@Data
@Builder
public class SaleAuditReport {

    private Long saleId;
    private String productCode;
    private int totalStock;
    private int reservedStock;
    private int availableStock;
    private long confirmedOrderCount;
    private long cancelledOrderCount;
    private long pendingOrderCount;
    private int totalQuantityInConfirmedOrders;

    /** Whether confirmed order quantities exactly match reservedStock (zero-overselling check). */
    private boolean inventoryBalanced;

    private Instant reportGeneratedAt;

    public String inventoryVerdict() {
        return inventoryBalanced
                ? "✅ PASS — Zero overselling confirmed."
                : "❌ FAIL — Inventory discrepancy detected! Investigate immediately.";
    }
}
