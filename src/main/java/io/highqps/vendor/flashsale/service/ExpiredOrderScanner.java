package io.highqps.vendor.flashsale.service;

import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpiredOrderScanner {

    private final OrderLifecycleService lifecycleService;
    private final Clock clock;
    private final int batchSize;

    public ExpiredOrderScanner(
            OrderLifecycleService lifecycleService,
            Clock clock,
            @Value("${flash-sale.expiry-batch-size:1000}") int batchSize) {
        this.lifecycleService = lifecycleService;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${flash-sale.expiry-scan-delay:100}")
    void cancelExpiredOrders() {
        Instant now = clock.instant();
        lifecycleService.cancelExpiredBatch(now, batchSize);
    }
}
