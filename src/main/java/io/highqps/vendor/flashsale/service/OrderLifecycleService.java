package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.domain.InventoryReturnOutbox;
import io.highqps.vendor.flashsale.domain.OrderStatus;
import io.highqps.vendor.flashsale.domain.SeckillOrder;
import io.highqps.vendor.flashsale.repository.InventoryReturnOutboxRepository;
import io.highqps.vendor.flashsale.repository.SeckillOrderRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderLifecycleService {

    private final SeckillOrderRepository orderRepository;
    private final InventoryReturnOutboxRepository outboxRepository;
    private final Clock clock;

    public OrderLifecycleService(
            SeckillOrderRepository orderRepository,
            InventoryReturnOutboxRepository outboxRepository,
            Clock clock) {
        this.orderRepository = orderRepository;
        this.outboxRepository = outboxRepository;
        this.clock = clock;
    }

    @Transactional
    public PaymentResult pay(UUID orderId, String userId) {
        SeckillOrder order = ownedOrder(orderId, userId);
        Instant now = clock.instant();
        if (order.getStatus() == OrderStatus.PAID) {
            return new PaymentResult(order, true);
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return new PaymentResult(order, false);
        }
        if (!now.isBefore(order.getExpiresAt())) {
            cancelPending(order, now);
            SeckillOrder current = orderRepository.findById(orderId).orElseThrow();
            return new PaymentResult(current, current.getStatus() == OrderStatus.PAID);
        }
        int updated = orderRepository.transition(
                orderId, OrderStatus.PENDING, OrderStatus.PAID, now, null);
        if (updated == 0) {
            SeckillOrder current = orderRepository.findById(orderId).orElseThrow();
            return new PaymentResult(current, current.getStatus() == OrderStatus.PAID);
        }
        return new PaymentResult(orderRepository.findById(orderId).orElseThrow(), true);
    }

    @Transactional
    public boolean cancelIfExpired(UUID orderId, Instant now) {
        SeckillOrder order = orderRepository.findById(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PENDING || now.isBefore(order.getExpiresAt())) {
            return false;
        }
        return cancelPending(order, now);
    }

    @Transactional
    public int cancelExpiredBatch(Instant now, int batchSize) {
        List<SeckillOrder> expiredOrders = orderRepository.lockExpiredBatch(now, batchSize);
        int cancelled = 0;
        for (SeckillOrder order : expiredOrders) {
            if (cancelPending(order, now)) {
                cancelled++;
            }
        }
        return cancelled;
    }

    private boolean cancelPending(SeckillOrder order, Instant now) {
        int updated = orderRepository.transition(
                order.getId(), OrderStatus.PENDING, OrderStatus.CANCELLED, null, now);
        if (updated == 1) {
            outboxRepository.save(InventoryReturnOutbox.forOrder(order, now));
            return true;
        }
        return false;
    }

    private SeckillOrder ownedOrder(UUID orderId, String userId) {
        SeckillOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NoSuchElementException("Order not found"));
        if (!order.getUserId().equals(userId)) {
            throw new NoSuchElementException("Order not found");
        }
        return order;
    }

    public record PaymentResult(SeckillOrder order, boolean paid) {
    }
}
