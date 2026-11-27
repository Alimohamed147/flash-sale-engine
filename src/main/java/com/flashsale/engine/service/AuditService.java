package com.flashsale.engine.service;

import com.flashsale.engine.dto.response.SaleAuditReport;

/**
 * Post-sale analytics: verifies inventory accuracy and surfaces KPIs.
 */
public interface AuditService {

    /**
     * Generates an audit report for a flash sale.
     * Verifies that {@code totalStock == reservedStock + availableStock} and
     * that confirmed order quantities sum to {@code reservedStock}.
     */
    SaleAuditReport generateReport(Long saleId);
}
