package com.flashsale.engine.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

/**
 * Uniform error envelope returned by {@link com.flashsale.engine.exception.GlobalExceptionHandler}.
 */
@Data
@Builder
public class ApiError {

    private int status;
    private String error;
    private String message;
    private String path;
    private Instant timestamp;
}
