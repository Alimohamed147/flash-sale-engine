package com.flashsale.engine.repository;

import com.flashsale.engine.domain.enums.SaleStatus;
import com.flashsale.engine.domain.model.FlashSale;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Data-access contract for {@link FlashSale} entities.
 *
 * <p>Exposes two locking strategies so the service layer can benchmark them:
 * <ul>
 *   <li><strong>Optimistic</strong> – {@link #findByIdWithOptimisticLock} uses
 *       the {@code @Version} column; retried on {@code OptimisticLockException}.</li>
 *   <li><strong>Pessimistic</strong> – {@link #findByIdWithPessimisticWriteLock} issues
 *       {@code SELECT … FOR UPDATE}, serialising concurrent reservations at DB level.</li>
 * </ul>
 */
public interface FlashSaleRepository extends JpaRepository<FlashSale, Long> {

    Optional<FlashSale> findByProductCode(String productCode);

    List<FlashSale> findByStatus(SaleStatus status);

    // ── Optimistic locking ────────────────────────────────────────────────────

    /**
     * Loads the sale with an optimistic read lock.
     * The {@code @Version} field guards against concurrent modifications;
     * stale writes throw {@link jakarta.persistence.OptimisticLockException}.
     */
    @Lock(LockModeType.OPTIMISTIC)
    @Query("SELECT fs FROM FlashSale fs WHERE fs.id = :id")
    Optional<FlashSale> findByIdWithOptimisticLock(@Param("id") Long id);

    // ── Pessimistic locking ───────────────────────────────────────────────────

    /**
     * Loads the sale with a pessimistic write lock ({@code SELECT … FOR UPDATE}).
     * Competing threads block until the current transaction commits or rolls back.
     * Use this strategy when optimistic retries become too expensive under extreme load.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT fs FROM FlashSale fs WHERE fs.id = :id")
    Optional<FlashSale> findByIdWithPessimisticWriteLock(@Param("id") Long id);

    // ── Atomic stock decrement (bypasses ORM for maximum throughput) ──────────

    /**
     * Atomically decrements {@code reservedStock} by {@code quantity} only when
     * sufficient stock remains. Returns the number of rows updated (0 = out of stock,
     * 1 = success). Runs entirely inside the caller's transaction.
     */
    @Modifying
    @Query("""
            UPDATE FlashSale fs
               SET fs.reservedStock = fs.reservedStock + :qty,
                   fs.updatedAt     = :now
             WHERE fs.id            = :id
               AND (fs.totalStock - fs.reservedStock) >= :qty
            """)
    int atomicDecrementStock(
            @Param("id")  Long id,
            @Param("qty") int quantity,
            @Param("now") Instant now);

    // ── Scheduled maintenance queries ─────────────────────────────────────────

    /** Finds all ACTIVE sales whose end time has passed (used by expiry scheduler). */
    @Query("SELECT fs FROM FlashSale fs WHERE fs.status = 'ACTIVE' AND fs.endsAt < :now")
    List<FlashSale> findExpiredActiveSales(@Param("now") Instant now);

    /** Finds all SCHEDULED sales whose start time has arrived (used by activation scheduler). */
    @Query("SELECT fs FROM FlashSale fs WHERE fs.status = 'SCHEDULED' AND fs.startsAt <= :now")
    List<FlashSale> findSalesReadyToActivate(@Param("now") Instant now);
}
