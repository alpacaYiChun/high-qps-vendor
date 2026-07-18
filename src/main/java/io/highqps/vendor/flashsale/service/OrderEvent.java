package io.highqps.vendor.flashsale.service;

import java.time.Instant;
import java.util.Map;

public record OrderEvent(
        long productId,
        String userId,
        String requestId,
        int quantity,
        Instant createdAt,
        Instant expiresAt) {

    public static OrderEvent from(Map<Object, Object> fields) {
        return new OrderEvent(
                Long.parseLong(required(fields, "productId")),
                required(fields, "userId"),
                required(fields, "requestId"),
                Integer.parseInt(required(fields, "quantity")),
                Instant.ofEpochMilli(Long.parseLong(required(fields, "createdAtMs"))),
                Instant.ofEpochMilli(Long.parseLong(required(fields, "expiresAtMs"))));
    }

    private static String required(Map<Object, Object> fields, String key) {
        Object value = fields.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Order event is missing field: " + key);
        }
        return value.toString();
    }
}
