package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.domain.OrderStatus;
import io.highqps.vendor.flashsale.domain.SeckillOrder;
import io.highqps.vendor.flashsale.repository.SeckillOrderRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ExpiredOrderScanner {

    private final SeckillOrderRepository orderRepository;
    private final OrderLifecycleService lifecycleService;
    private final Clock clock;

    public ExpiredOrderScanner(
            SeckillOrderRepository orderRepository,
            OrderLifecycleService lifecycleService,
            Clock clock) {
        this.orderRepository = orderRepository;
        this.lifecycleService = lifecycleService;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${flash-sale.expiry-scan-delay:1000}")
    void cancelExpiredOrders() {
        Instant now = clock.instant();
        List<SeckillOrder> expired = orderRepository
                .findTop100ByStatusAndExpiresAtBeforeOrderByExpiresAtAsc(OrderStatus.PENDING, now);
        expired.forEach(order -> lifecycleService.cancelIfExpired(order.getId(), now));
    }
}
