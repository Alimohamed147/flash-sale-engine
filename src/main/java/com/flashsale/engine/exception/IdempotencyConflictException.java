package com.flashsale.engine.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when an idempotency key is received while a previous request with the same key
 * is still being processed. Maps to HTTP {@code 409 Conflict} with a Retry-After header.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String key) {
        super("Request with idempotency key [" + key + "] is still being processed. Retry after a moment.");
    }
}
