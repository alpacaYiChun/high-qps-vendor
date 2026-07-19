package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.repository.SeckillOrderRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReservationMaterializationReconciler {

    private static final Logger log = LoggerFactory.getLogger(ReservationMaterializationReconciler.class);

    private final RedisReservationGateway reservationGateway;
    private final ReservationEventPublisher eventPublisher;
    private final SeckillOrderRepository orderRepository;
    private final FlashSaleProperties properties;
    private final Clock clock;
    private final MeterRegistry meterRegistry;

    public ReservationMaterializationReconciler(
            RedisReservationGateway reservationGateway,
            ReservationEventPublisher eventPublisher,
            SeckillOrderRepository orderRepository,
            FlashSaleProperties properties,
            Clock clock,
            MeterRegistry meterRegistry) {
        this.reservationGateway = reservationGateway;
        this.eventPublisher = eventPublisher;
        this.orderRepository = orderRepository;
        this.properties = properties;
        this.clock = clock;
        this.meterRegistry = meterRegistry;
    }

    @Scheduled(fixedDelayString = "${flash-sale.materialization-reconciliation-poll-delay:5000}")
    void reconcileMissingOrders() {
        Instant now = clock.instant();
        for (int partition = 0; partition < properties.redisPartitionCount(); partition++) {
            int currentPartition = partition;
            List<ReservationEvent> events = reservationGateway.claimUnmaterialized(partition, now).stream()
                    .map(requestId -> reservationGateway.findReservation(currentPartition, requestId))
                    .flatMap(java.util.Optional::stream)
                    .toList();
            if (events.isEmpty()) {
                continue;
            }
            Set<String> existingRequestIds = orderRepository.findExistingRequestIds(
                    events.stream().map(ReservationEvent::requestId).toList());
            events.forEach(event -> {
                if (existingRequestIds.contains(event.requestId())) {
                    reservationGateway.markMaterialized(event);
                    return;
                }
                meterRegistry.counter("flash_sale.reservation.materialization_replayed").increment();
                eventPublisher.publish(event).exceptionally(exception -> {
                    log.error("Reservation {} has no durable order and replay failed",
                            event.eventId(), exception);
                    return null;
                });
            });
        }
    }
}
