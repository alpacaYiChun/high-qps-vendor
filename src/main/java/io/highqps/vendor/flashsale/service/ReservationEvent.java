package io.highqps.vendor.flashsale.service;

import java.time.Instant;

public record ReservationEvent(
        String eventId,
        int schemaVersion,
        String campaignId,
        long productId,
        String userId,
        String requestId,
        int quantity,
        Instant createdAt,
        Instant expiresAt) {

    public static ReservationEvent create(
            String campaignId,
            long productId,
            String userId,
            String requestId,
            Instant createdAt,
            Instant expiresAt) {
        return new ReservationEvent(
                campaignId + ':' + requestId,
                1,
                campaignId,
                productId,
                userId,
                requestId,
                1,
                createdAt,
                expiresAt);
    }
}
