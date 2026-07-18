package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.domain.InventoryReturnOutbox;
import io.highqps.vendor.flashsale.repository.InventoryReturnOutboxRepository;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class InventoryReturnPublisher {

    private static final Logger log = LoggerFactory.getLogger(InventoryReturnPublisher.class);

    private final InventoryReturnOutboxRepository outboxRepository;
    private final RedisReservationGateway reservationGateway;
    private final Clock clock;

    public InventoryReturnPublisher(
            InventoryReturnOutboxRepository outboxRepository,
            RedisReservationGateway reservationGateway,
            Clock clock) {
        this.outboxRepository = outboxRepository;
        this.reservationGateway = reservationGateway;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${flash-sale.outbox-poll-delay:500}")
    @Transactional
    void publishInventoryReturns() {
        List<InventoryReturnOutbox> events = outboxRepository
                .findTop100ByProcessedAtIsNullOrderByCreatedAtAsc();
        for (InventoryReturnOutbox event : events) {
            try {
                reservationGateway.restore(
                        event.getProductId(),
                        event.getUserId(),
                        event.getRequestId(),
                        event.getQuantity());
                // A zero result is also terminal: it means another retry already restored it,
                // or the reservation marker no longer belongs to this request.
                event.markProcessed(clock.instant());
            } catch (Exception exception) {
                event.recordFailure(exception.getMessage());
                log.warn("Inventory return {} will be retried", event.getId(), exception);
            }
        }
    }
}
