package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReservationBacklogMetrics {

    private static final Logger log = LoggerFactory.getLogger(ReservationBacklogMetrics.class);

    private final RedisReservationGateway reservationGateway;
    private final FlashSaleProperties properties;
    private final AtomicLong unpublished = new AtomicLong();
    private final AtomicLong unmaterialized = new AtomicLong();

    public ReservationBacklogMetrics(
            RedisReservationGateway reservationGateway,
            FlashSaleProperties properties,
            MeterRegistry meterRegistry) {
        this.reservationGateway = reservationGateway;
        this.properties = properties;
        meterRegistry.gauge("flash_sale.reservation.unpublished", unpublished);
        meterRegistry.gauge("flash_sale.reservation.unmaterialized", unmaterialized);
    }

    @Scheduled(fixedDelayString = "${flash-sale.backlog-metric-delay:10000}")
    void refresh() {
        try {
            long unpublishedTotal = 0;
            long unmaterializedTotal = 0;
            for (int partition = 0; partition < properties.redisPartitionCount(); partition++) {
                unpublishedTotal += reservationGateway.unpublishedCount(partition);
                unmaterializedTotal += reservationGateway.unmaterializedCount(partition);
            }
            unpublished.set(unpublishedTotal);
            unmaterialized.set(unmaterializedTotal);
        } catch (Exception exception) {
            log.warn("Unable to refresh reservation backlog metrics", exception);
        }
    }
}
