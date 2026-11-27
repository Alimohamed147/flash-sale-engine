package com.flashsale.engine.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when a purchase request is received for a sale that has no remaining stock.
 * Maps to HTTP {@code 409 Conflict}.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class OutOfStockException extends RuntimeException {

    public OutOfStockException(Long saleId) {
        super("Flash sale [id=" + saleId + "] is out of stock.");
    }

    public OutOfStockException(String message) {
        super(message);
    }
}
