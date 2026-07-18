package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.domain.SeckillOrder;
import io.highqps.vendor.flashsale.repository.SeckillOrderRepository;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderCreationService {

    private final SeckillOrderRepository orderRepository;

    public OrderCreationService(SeckillOrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Transactional
    public void createIdempotently(OrderEvent event) {
        if (orderRepository.findByRequestId(event.requestId()).isPresent()) {
            return;
        }
        UUID orderId = UUID.nameUUIDFromBytes(event.requestId().getBytes(StandardCharsets.UTF_8));
        orderRepository.saveAndFlush(SeckillOrder.pending(
                orderId,
                event.requestId(),
                event.userId(),
                event.productId(),
                event.quantity(),
                event.createdAt(),
                event.expiresAt()));
    }
}
