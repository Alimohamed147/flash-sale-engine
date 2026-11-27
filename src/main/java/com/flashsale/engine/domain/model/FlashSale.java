package com.flashsale.engine.domain.model;

import com.flashsale.engine.domain.enums.SaleStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Represents a flash-sale event for a specific product.
 *
 * <p>A {@code FlashSale} owns the authoritative stock counters:
 * <ul>
 *   <li>{@code totalStock}     – original quantity loaded at sale creation</li>
 *   <li>{@code reservedStock}  – units atomically decremented on each successful reservation</li>
 * </ul>
 *
 * <p>The available stock at any point is {@code totalStock - reservedStock}.
 * Both optimistic-lock ({@code @Version}) and pessimistic-lock paths are exercised
 * through the {@link com.flashsale.engine.repository.FlashSaleRepository}.
 */
@Entity
@Table(name = "flash_sales")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FlashSale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Human-readable name shown to customers (e.g. "PS5 Console Drop"). */
    @Column(nullable = false, length = 200)
    private String name;

    /** Short SKU-style identifier used by integrations. */
    @Column(nullable = false, unique = true, length = 50)
    private String productCode;

    /** Original retail price, displayed for marketing purposes. */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal originalPrice;

    /** Discounted flash-sale price charged to customers. */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal salePrice;

    /** Total units made available at sale creation. Never mutated post-creation. */
    @Column(nullable = false)
    private int totalStock;

    /**
     * Units successfully reserved so far.
     * Mutated exclusively via atomic SQL or Hibernate optimistic-lock paths.
     */
    @Column(nullable = false)
    private int reservedStock;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SaleStatus status;

    @Column(nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private Instant endsAt;

    /**
     * Optimistic-lock version column.
     * Hibernate increments this on every UPDATE; a stale read triggers
     * {@link jakarta.persistence.OptimisticLockException}, which the service
     * layer retries with exponential back-off.
     */
    @Version
    @Column(nullable = false)
    private Long version;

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

    /** Returns the number of units still available for reservation. */
    public int availableStock() {
        return totalStock - reservedStock;
    }

    /** Returns {@code true} if at least {@code quantity} units can still be reserved. */
    public boolean hasStock(int quantity) {
        return availableStock() >= quantity;
    }

    /** Returns {@code true} if the sale is currently within its time window and ACTIVE. */
    public boolean isOpen() {
        Instant now = Instant.now();
        return status == SaleStatus.ACTIVE && now.isAfter(startsAt) && now.isBefore(endsAt);
    }
}
