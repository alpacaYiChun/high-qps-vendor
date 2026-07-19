package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Qualifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class ReservationEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(ReservationEventPublisher.class);

    private final KafkaTemplate<String, ReservationEvent> kafkaTemplate;
    private final RedisReservationGateway reservationGateway;
    private final FlashSaleProperties properties;
    private final Clock clock;
    private final MeterRegistry meterRegistry;
    private final Executor markerExecutor;

    public ReservationEventPublisher(
            KafkaTemplate<String, ReservationEvent> kafkaTemplate,
            RedisReservationGateway reservationGateway,
            FlashSaleProperties properties,
            Clock clock,
            MeterRegistry meterRegistry,
            @Qualifier("reservationMarkerExecutor") Executor markerExecutor) {
        this.kafkaTemplate = kafkaTemplate;
        this.reservationGateway = reservationGateway;
        this.properties = properties;
        this.clock = clock;
        this.meterRegistry = meterRegistry;
        this.markerExecutor = markerExecutor;
    }

    public void publishAndAwaitBrokerAck(ReservationEvent event) {
        try {
            publish(event).get(properties.publicationTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            meterRegistry.counter("flash_sale.reservation.publication_failed").increment();
            throw new ReservationPublicationException(
                    "Reservation is retained for recovery; request thread was interrupted", exception);
        } catch (Exception exception) {
            meterRegistry.counter("flash_sale.reservation.publication_failed").increment();
            throw new ReservationPublicationException(
                    "Reservation is retained for recovery; retry with the same Idempotency-Key", exception);
        }
    }

    public CompletableFuture<Void> publish(ReservationEvent event) {
        CompletableFuture<org.springframework.kafka.support.SendResult<String, ReservationEvent>> brokerAck =
                kafkaTemplate.send(
                        properties.messaging().reservationTopic(), event.requestId(), event);
        brokerAck.whenComplete((sendResult, failure) -> {
            if (failure != null) {
                return;
            }
            meterRegistry.counter("flash_sale.reservation.published").increment();
            markerExecutor.execute(() -> {
                try {
                    reservationGateway.markPublished(event, clock.instant());
                } catch (Exception exception) {
                    // Kafka already committed the event. Leaving the Redis publication marker
                    // causes a safe duplicate retry, which the database inbox suppresses.
                    log.warn("Kafka acknowledged reservation {}, but Redis publication marker failed",
                            event.eventId(), exception);
                }
            });
        });
        return brokerAck.thenApply(sendResult -> null);
    }
}
