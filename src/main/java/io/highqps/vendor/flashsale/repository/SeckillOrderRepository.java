package io.highqps.vendor.flashsale.repository;

import io.highqps.vendor.flashsale.domain.OrderStatus;
import io.highqps.vendor.flashsale.domain.SeckillOrder;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeckillOrderRepository extends JpaRepository<SeckillOrder, UUID> {

    Optional<SeckillOrder> findByRequestId(String requestId);

    List<SeckillOrder> findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(
            OrderStatus status, Instant expiresAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SeckillOrder o
               set o.status = :nextStatus,
                   o.paidAt = :paidAt,
                   o.cancelledAt = :cancelledAt,
                   o.version = o.version + 1
             where o.id = :id and o.status = :expectedStatus
            """)
    int transition(
            @Param("id") UUID id,
            @Param("expectedStatus") OrderStatus expectedStatus,
            @Param("nextStatus") OrderStatus nextStatus,
            @Param("paidAt") Instant paidAt,
            @Param("cancelledAt") Instant cancelledAt);

    @Query("""
            select coalesce(sum(o.quantity), 0)
              from SeckillOrder o
             where o.productId = :productId and o.status in :statuses
            """)
    long reservedQuantity(
            @Param("productId") long productId,
            @Param("statuses") Collection<OrderStatus> statuses);
}
