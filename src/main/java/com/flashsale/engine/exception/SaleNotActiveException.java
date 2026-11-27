package com.flashsale.engine.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when a purchase request is made against a sale that is not currently ACTIVE
 * (e.g. SCHEDULED, SOLD_OUT, or ENDED). Maps to HTTP {@code 422 Unprocessable Entity}.
 */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class SaleNotActiveException extends RuntimeException {

    public SaleNotActiveException(Long saleId, String status) {
        super("Flash sale [id=" + saleId + "] is not active (current status: " + status + ").");
    }
}
