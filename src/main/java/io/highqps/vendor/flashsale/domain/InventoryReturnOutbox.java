package io.highqps.vendor.flashsale.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_return_outbox")
public class InventoryReturnOutbox {

    @Id
    private UUID id;

    @Column(name = "order_id", nullable = false, unique = true)
    private UUID orderId;

    @Column(name = "request_id", nullable = false, length = 80)
    private String requestId;

    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    @Column(name = "product_id", nullable = false)
    private long productId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_error", length = 500)
    private String lastError;

    protected InventoryReturnOutbox() {
    }

    public static InventoryReturnOutbox forOrder(SeckillOrder order, Instant now) {
        InventoryReturnOutbox event = new InventoryReturnOutbox();
        event.id = UUID.randomUUID();
        event.orderId = order.getId();
        event.requestId = order.getRequestId();
        event.userId = order.getUserId();
        event.productId = order.getProductId();
        event.quantity = order.getQuantity();
        event.createdAt = now;
        return event;
    }

    public void markProcessed(Instant now) {
        this.processedAt = now;
        this.lastError = null;
    }

    public void recordFailure(String error) {
        this.attemptCount++;
        this.lastError = error == null ? "unknown" : error.substring(0, Math.min(500, error.length()));
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getUserId() {
        return userId;
    }

    public long getProductId() {
        return productId;
    }

    public int getQuantity() {
        return quantity;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
