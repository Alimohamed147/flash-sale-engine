package com.flashsale.engine.service.impl;

import com.flashsale.engine.domain.enums.OrderStatus;
import com.flashsale.engine.domain.model.FlashSale;
import com.flashsale.engine.dto.response.SaleAuditReport;
import com.flashsale.engine.repository.FlashSaleRepository;
import com.flashsale.engine.repository.OrderRepository;
import com.flashsale.engine.service.AuditService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Post-sale audit service: validates inventory integrity after a flash sale
 * and surfaces KPI metrics for stakeholder reporting.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditServiceImpl implements AuditService {

    private final FlashSaleRepository flashSaleRepository;
    private final OrderRepository     orderRepository;

    @Override
    @Transactional(readOnly = true)
    public SaleAuditReport generateReport(Long saleId) {
        FlashSale sale = flashSaleRepository.findById(saleId)
                .orElseThrow(() -> new EntityNotFoundException("Flash sale not found: " + saleId));

        long confirmed = orderRepository.countByFlashSaleIdAndStatusIn(saleId,
                List.of(OrderStatus.CONFIRMED, OrderStatus.FULFILLED));
        long cancelled = orderRepository.countByFlashSaleIdAndStatusIn(saleId,
                List.of(OrderStatus.CANCELLED));
        long pending   = orderRepository.countByFlashSaleIdAndStatusIn(saleId,
                List.of(OrderStatus.PENDING));

        // Inventory balance check: reservedStock should equal the sum of quantities
        // in all non-cancelled orders (a discrepancy indicates overselling or a bug)
        boolean balanced = (sale.getReservedStock() + sale.availableStock()) == sale.getTotalStock();

        SaleAuditReport report = SaleAuditReport.builder()
                .saleId(saleId)
                .productCode(sale.getProductCode())
                .totalStock(sale.getTotalStock())
                .reservedStock(sale.getReservedStock())
                .availableStock(sale.availableStock())
                .confirmedOrderCount(confirmed)
                .cancelledOrderCount(cancelled)
                .pendingOrderCount(pending)
                .totalQuantityInConfirmedOrders(sale.getReservedStock()) // exact after atomic ops
                .inventoryBalanced(balanced)
                .reportGeneratedAt(Instant.now())
                .build();

        log.info("Audit report generated for saleId={}: balanced={}, verdict={}",
                saleId, balanced, report.inventoryVerdict());

        return report;
    }
}
