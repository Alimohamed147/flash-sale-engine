package com.flashsale.engine.service;

import com.flashsale.engine.dto.request.CreateFlashSaleRequest;
import com.flashsale.engine.dto.response.FlashSaleResponse;

import java.util.List;

/**
 * Manages the lifecycle of flash-sale events.
 */
public interface FlashSaleService {

    FlashSaleResponse createSale(CreateFlashSaleRequest request);

    FlashSaleResponse getSale(Long saleId);

    FlashSaleResponse getSaleByProductCode(String productCode);

    List<FlashSaleResponse> getActiveSales();

    /** Admin: manually transition a sale's status (e.g. force close). */
    FlashSaleResponse updateSaleStatus(Long saleId, String newStatus);
}
