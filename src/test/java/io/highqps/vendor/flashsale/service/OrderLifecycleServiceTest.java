package io.highqps.vendor.flashsale.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.highqps.vendor.flashsale.domain.OrderStatus;
import io.highqps.vendor.flashsale.domain.SeckillOrder;
import io.highqps.vendor.flashsale.repository.InventoryReturnOutboxRepository;
import io.highqps.vendor.flashsale.repository.SeckillOrderRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderLifecycleServiceTest {

    @Mock
    SeckillOrderRepository orderRepository;

    @Mock
    InventoryReturnOutboxRepository outboxRepository;

    @Test
    void cancellationAndOutboxAreCreatedTogether() {
        Instant now = Instant.parse("2026-07-18T12:05:01Z");
        UUID id = UUID.randomUUID();
        SeckillOrder order = SeckillOrder.pending(
                id, "request-01", "u1", 1001, 1,
                now.minusSeconds(301), now.minusSeconds(1));
        when(orderRepository.findById(id)).thenReturn(Optional.of(order));
        when(orderRepository.transition(id, OrderStatus.PENDING, OrderStatus.CANCELLED, null, now))
                .thenReturn(1);
        when(outboxRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        OrderLifecycleService service = new OrderLifecycleService(
                orderRepository, outboxRepository, Clock.fixed(now, ZoneOffset.UTC));

        boolean cancelled = service.cancelIfExpired(id, now);

        assertThat(cancelled).isTrue();
        verify(outboxRepository).save(any());
    }
}
