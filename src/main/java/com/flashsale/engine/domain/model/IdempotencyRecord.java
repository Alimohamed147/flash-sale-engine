package com.flashsale.engine.domain.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Idempotency store: persists the result of the first execution so that
 * subsequent identical requests return the cached response without re-running
 * any reservation or payment logic.
 *
 * <p>The engine writes an {@code IdempotencyRecord} <em>before</em> performing
 * the reservation. If a duplicate request arrives while the first is still
 * in-flight, it will find the record in a {@code PROCESSING} state and receive
 * a {@code 409 Conflict} to retry after a short delay (the idempotency window).
 */
@Entity
@Table(
    name = "idempotency_records",
    indexes = @Index(name = "idx_idempotency_key", columnList = "idempotency_key", unique = true)
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IdempotencyRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 36)
    private String idempotencyKey;

    /**
     * JSON snapshot of the HTTP response body returned on the first successful execution.
     * Replayed verbatim on duplicate calls.
     */
    @Column(columnDefinition = "TEXT")
    private String responseBody;

    /** HTTP status code of the first response (e.g. 202). */
    private int httpStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProcessingState state;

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

    public enum ProcessingState {
        PROCESSING,
        COMPLETED,
        FAILED
    }
}
