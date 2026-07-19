package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReservationPublicationRecovery {

    private static final Logger log = LoggerFactory.getLogger(ReservationPublicationRecovery.class);

    private final RedisReservationGateway reservationGateway;
    private final ReservationEventPublisher eventPublisher;
    private final FlashSaleProperties properties;
    private final Clock clock;

    public ReservationPublicationRecovery(
            RedisReservationGateway reservationGateway,
            ReservationEventPublisher eventPublisher,
            FlashSaleProperties properties,
            Clock clock) {
        this.reservationGateway = reservationGateway;
        this.eventPublisher = eventPublisher;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${flash-sale.publication-recovery-poll-delay:1000}")
    void recoverUnpublishedReservations() {
        Instant now = clock.instant();
        for (int partition = 0; partition < properties.redisPartitionCount(); partition++) {
            int currentPartition = partition;
            reservationGateway.claimUnpublished(partition, now).forEach(requestId ->
                    reservationGateway.findReservation(currentPartition, requestId).ifPresent(event ->
                            eventPublisher.publish(event).exceptionally(exception -> {
                                log.warn("Reservation {} publication will be retried after its lease",
                                        event.eventId(), exception);
                                return null;
                            })));
        }
    }
}
