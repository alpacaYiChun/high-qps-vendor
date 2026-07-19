package io.highqps.vendor.flashsale.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ReservationEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ReservationEventConsumer.class);

    private final OrderCreationService orderCreationService;
    private final RedisReservationGateway reservationGateway;

    public ReservationEventConsumer(
            OrderCreationService orderCreationService,
            RedisReservationGateway reservationGateway) {
        this.orderCreationService = orderCreationService;
        this.reservationGateway = reservationGateway;
    }

    @KafkaListener(
            topics = "${flash-sale.messaging.reservation-topic}",
            groupId = "${spring.kafka.consumer.group-id}",
            concurrency = "${flash-sale.messaging.consumer-concurrency:8}")
    void consume(ReservationEvent event) {
        if (event.schemaVersion() != 1) {
            throw new IllegalArgumentException("Unsupported reservation schema version: " + event.schemaVersion());
        }
        orderCreationService.createIdempotently(event);
        try {
            reservationGateway.markMaterialized(event);
        } catch (Exception exception) {
            // The database transaction has committed. Do not replay solely because the cleanup
            // marker failed; the reconciliation worker checks the database and repairs it.
            log.warn("Order exists but reservation {} materialization marker failed", event.eventId(), exception);
        }
    }
}
