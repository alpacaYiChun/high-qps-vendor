package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.domain.SeckillOrder;
import io.highqps.vendor.flashsale.repository.SeckillOrderRepository;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderQueryService {

    private final SeckillOrderRepository orderRepository;

    public OrderQueryService(SeckillOrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Transactional(readOnly = true)
    public Optional<SeckillOrder> byRequestId(String requestId, String userId) {
        return orderRepository.findByRequestId(requestId)
                .filter(order -> order.getUserId().equals(userId));
    }

    @Transactional(readOnly = true)
    public SeckillOrder byId(UUID id, String userId) {
        return orderRepository.findById(id)
                .filter(order -> order.getUserId().equals(userId))
                .orElseThrow(() -> new NoSuchElementException("Order not found"));
    }
}
