package io.highqps.vendor.flashsale.web;

import io.highqps.vendor.flashsale.domain.SeckillOrder;
import io.highqps.vendor.flashsale.service.OrderLifecycleService;
import io.highqps.vendor.flashsale.service.OrderExpiredException;
import io.highqps.vendor.flashsale.service.OrderQueryService;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderQueryService queryService;
    private final OrderLifecycleService lifecycleService;

    public OrderController(OrderQueryService queryService, OrderLifecycleService lifecycleService) {
        this.queryService = queryService;
        this.lifecycleService = lifecycleService;
    }

    @GetMapping("/by-request/{requestId}")
    public ResponseEntity<OrderResponse> byRequestId(
            @PathVariable @Pattern(regexp = "[A-Za-z0-9._:-]{8,80}") String requestId,
            @RequestHeader("X-User-Id") @Size(min = 1, max = 100) String userId) {
        return queryService.byRequestId(requestId, userId)
                .map(order -> ResponseEntity.ok(OrderResponse.from(order)))
                .orElseGet(() -> ResponseEntity.accepted().body(OrderResponse.processing(requestId)));
    }

    @GetMapping("/{orderId}")
    public OrderResponse byId(
            @PathVariable UUID orderId,
            @RequestHeader("X-User-Id") @Size(min = 1, max = 100) String userId) {
        return OrderResponse.from(queryService.byId(orderId, userId));
    }

    @PostMapping("/{orderId}/pay")
    public OrderResponse pay(
            @PathVariable UUID orderId,
            @RequestHeader("X-User-Id") @Size(min = 1, max = 100) String userId) {
        OrderLifecycleService.PaymentResult result = lifecycleService.pay(orderId, userId);
        if (!result.paid()) {
            throw new OrderExpiredException();
        }
        return OrderResponse.from(result.order());
    }

    public record OrderResponse(
            UUID orderId,
            String requestId,
            Long productId,
            String status,
            Instant createdAt,
            Instant expiresAt,
            Instant paidAt,
            Instant cancelledAt) {

        static OrderResponse processing(String requestId) {
            return new OrderResponse(null, requestId, null, "PROCESSING", null, null, null, null);
        }

        static OrderResponse from(SeckillOrder order) {
            return new OrderResponse(
                    order.getId(),
                    order.getRequestId(),
                    order.getProductId(),
                    order.getStatus().name(),
                    order.getCreatedAt(),
                    order.getExpiresAt(),
                    order.getPaidAt(),
                    order.getCancelledAt());
        }
    }
}
