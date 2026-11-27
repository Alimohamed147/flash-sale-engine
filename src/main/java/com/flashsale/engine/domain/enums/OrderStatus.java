package com.flashsale.engine.domain.enums;

/**
 * Lifecycle states of a flash-sale order.
 *
 * <pre>
 *  PENDING  ──► CONFIRMED ──► FULFILLED
 *      └────────────────────► CANCELLED
 * </pre>
 */
public enum OrderStatus {

    /** Reservation accepted; background processing queued. */
    PENDING,

    /** Payment and shipping details verified by the worker pool. */
    CONFIRMED,

    /** Physical or digital item dispatched. */
    FULFILLED,

    /** Reservation released back to inventory (timeout / payment failure). */
    CANCELLED
}
