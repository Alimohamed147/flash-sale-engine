package com.flashsale.engine.repository;

import com.flashsale.engine.domain.enums.OrderStatus;
import com.flashsale.engine.domain.model.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Data-access contract for {@link Order} entities.
 */
public interface OrderRepository extends JpaRepository<Order, UUID> {

    Optional<Order> findByIdempotencyKey(String idempotencyKey);

    Page<Order> findByCustomerId(String customerId, Pageable pageable);

    Page<Order> findByFlashSaleId(Long flashSaleId, Pageable pageable);

    /** Counts confirmed/fulfilled orders for a given sale — used in audit reports. */
    @Query("SELECT COUNT(o) FROM Order o WHERE o.flashSale.id = :saleId AND o.status IN :statuses")
    long countByFlashSaleIdAndStatusIn(
            @Param("saleId")   Long saleId,
            @Param("statuses") java.util.Collection<OrderStatus> statuses);

    /** Bulk-cancel all PENDING orders for a sale (invoked when a sale expires). */
    @Modifying
    @Query("UPDATE Order o SET o.status = com.flashsale.engine.domain.enums.OrderStatus.CANCELLED, o.updatedAt = :now WHERE o.flashSale.id = :saleId AND o.status = com.flashsale.engine.domain.enums.OrderStatus.PENDING")
    int cancelPendingOrdersForSale(@Param("saleId") Long saleId, @Param("now") Instant now);
}
