package io.highqps.vendor.flashsale.repository;

import io.highqps.vendor.flashsale.domain.OrderStatus;
import io.highqps.vendor.flashsale.domain.SeckillOrder;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeckillOrderRepository extends JpaRepository<SeckillOrder, UUID> {

    Optional<SeckillOrder> findByRequestId(String requestId);

    @Query("select o.requestId from SeckillOrder o where o.requestId in :requestIds")
    Set<String> findExistingRequestIds(@Param("requestIds") Collection<String> requestIds);

    @Query(value = """
            SELECT *
              FROM seckill_order
             WHERE status = 'PENDING'
               AND expires_at <= :now
             ORDER BY expires_at
             LIMIT :batchSize
             FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<SeckillOrder> lockExpiredBatch(
            @Param("now") Instant now,
            @Param("batchSize") int batchSize);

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
