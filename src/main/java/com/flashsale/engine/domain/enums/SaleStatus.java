package com.flashsale.engine.domain.enums;

/**
 * Operational state of a flash-sale event.
 */
public enum SaleStatus {

    /** Scheduled but not yet open for purchases. */
    SCHEDULED,

    /** Actively accepting purchase requests. */
    ACTIVE,

    /** Stock fully sold out before the scheduled end time. */
    SOLD_OUT,

    /** Sale window has closed. */
    ENDED
}
