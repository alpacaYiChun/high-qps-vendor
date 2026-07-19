package io.highqps.vendor.flashsale.repository;

import io.highqps.vendor.flashsale.domain.InventoryReturnOutbox;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryReturnOutboxRepository extends JpaRepository<InventoryReturnOutbox, UUID> {

    @Query(value = """
            SELECT *
              FROM inventory_return_outbox
             WHERE processed_at IS NULL
             ORDER BY created_at
             LIMIT :batchSize
             FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<InventoryReturnOutbox> lockUnprocessedBatch(@Param("batchSize") int batchSize);
}
