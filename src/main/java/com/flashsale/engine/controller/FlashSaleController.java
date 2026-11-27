package com.flashsale.engine.controller;

import com.flashsale.engine.dto.request.CreateFlashSaleRequest;
import com.flashsale.engine.dto.response.FlashSaleResponse;
import com.flashsale.engine.dto.response.SaleAuditReport;
import com.flashsale.engine.service.AuditService;
import com.flashsale.engine.service.FlashSaleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST API for managing flash-sale events.
 *
 * <h3>Endpoint summary</h3>
 * <pre>
 *  POST   /api/v1/admin/sales              — Create a flash sale     [ADMIN]
 *  GET    /api/v1/sales/{saleId}           — Get sale details        [PUBLIC]
 *  GET    /api/v1/sales/active             — List active sales       [PUBLIC]
 *  GET    /api/v1/sales/code/{code}        — Lookup by product code  [PUBLIC]
 *  PATCH  /api/v1/admin/sales/{id}/status  — Update sale status      [ADMIN]
 *  GET    /api/v1/admin/sales/{id}/audit   — Inventory audit report  [ADMIN]
 * </pre>
 */
@RestController
@RequiredArgsConstructor
public class FlashSaleController {

    private final FlashSaleService flashSaleService;
    private final AuditService     auditService;

    // ── Admin endpoints ───────────────────────────────────────────────────────

    @PostMapping("/api/v1/admin/sales")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FlashSaleResponse> createSale(@Valid @RequestBody CreateFlashSaleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(flashSaleService.createSale(request));
    }

    @PatchMapping("/api/v1/admin/sales/{saleId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<FlashSaleResponse> updateStatus(
            @PathVariable Long saleId,
            @RequestParam String status) {
        return ResponseEntity.ok(flashSaleService.updateSaleStatus(saleId, status));
    }

    @GetMapping("/api/v1/admin/sales/{saleId}/audit")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SaleAuditReport> auditSale(@PathVariable Long saleId) {
        return ResponseEntity.ok(auditService.generateReport(saleId));
    }

    // ── Public endpoints ──────────────────────────────────────────────────────

    @GetMapping("/api/v1/sales/{saleId}")
    public ResponseEntity<FlashSaleResponse> getSale(@PathVariable Long saleId) {
        return ResponseEntity.ok(flashSaleService.getSale(saleId));
    }

    @GetMapping("/api/v1/sales/active")
    public ResponseEntity<List<FlashSaleResponse>> getActiveSales() {
        return ResponseEntity.ok(flashSaleService.getActiveSales());
    }

    @GetMapping("/api/v1/sales/code/{productCode}")
    public ResponseEntity<FlashSaleResponse> getSaleByCode(@PathVariable String productCode) {
        return ResponseEntity.ok(flashSaleService.getSaleByProductCode(productCode));
    }
}
