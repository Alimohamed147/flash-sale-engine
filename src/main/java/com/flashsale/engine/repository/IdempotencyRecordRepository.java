package com.flashsale.engine.repository;

import com.flashsale.engine.domain.model.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

/**
 * Data-access contract for {@link IdempotencyRecord} entities.
 */
public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, Long> {

    Optional<IdempotencyRecord> findByIdempotencyKey(String idempotencyKey);

    /** Purges records older than the retention window (run nightly). */
    void deleteByCreatedAtBefore(Instant cutoff);
}
