package io.highqps.vendor.flashsale.repository;

import io.highqps.vendor.flashsale.domain.InventoryReturnOutbox;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryReturnOutboxRepository extends JpaRepository<InventoryReturnOutbox, UUID> {

    List<InventoryReturnOutbox> findTop100ByProcessedAtIsNullOrderByCreatedAtAsc();
}
