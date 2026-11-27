package com.flashsale.engine.domain.model;

import com.flashsale.engine.domain.enums.OrderStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Records a customer's inventory reservation and subsequent order lifecycle.
 *
 * <p>An {@code Order} is created synchronously during the reservation handoff and
 * immediately returned as a {@code 202 Accepted} response. All downstream processing
 * (payment verification, fulfilment dispatch) is handled by the
 * {@link com.flashsale.engine.worker.OrderFulfillmentWorker}.
 *
 * <h3>Idempotency</h3>
 * <p>The {@code idempotencyKey} column carries a {@code UNIQUE} constraint, so a
 * duplicate-request scenario (user clicking "Buy" twice) results in a database
 * constraint violation that the service layer catches and converts into a safe
 * repeat response without double-processing.
 */
@Entity
@Table(
    name = "orders",
    indexes = {
        @Index(name = "idx_orders_idempotency_key", columnList = "idempotency_key", unique = true),
        @Index(name = "idx_orders_customer_id",    columnList = "customer_id"),
        @Index(name = "idx_orders_flash_sale_id",  columnList = "flash_sale_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * Client-supplied UUID that makes this operation idempotent.
     * Stored with a UNIQUE constraint; duplicate keys short-circuit to the
     * existing order without re-executing reservation logic.
     */
    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 36)
    private String idempotencyKey;

    @Column(name = "customer_id", nullable = false, updatable = false, length = 36)
    private String customerId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "flash_sale_id", nullable = false, updatable = false)
    private FlashSale flashSale;

    @Column(nullable = false)
    private int quantity;

    /** Price locked at reservation time (snapshot of {@code FlashSale.salePrice}). */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    /** Worker pool fills this once payment processing succeeds. */
    @Column(length = 100)
    private String paymentReference;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    private void onPersist() {
        createdAt = Instant.now();
        updatedAt = Instant.now();
    }

    @PreUpdate
    private void onUpdate() {
        updatedAt = Instant.now();
    }

    // ── Domain helpers ────────────────────────────────────────────────────────

    /** Convenience total without full-service involvement. */
    public BigDecimal totalAmount() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }

    /** Returns {@code true} if the order is in a terminal state (no more transitions). */
    public boolean isTerminal() {
        return status == OrderStatus.FULFILLED || status == OrderStatus.CANCELLED;
    }
}
