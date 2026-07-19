package io.highqps.vendor.flashsale.service;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderCreationService {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final Clock clock;

    public OrderCreationService(NamedParameterJdbcTemplate jdbcTemplate, Clock clock) {
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Transactional
    public void createIdempotently(ReservationEvent event) {
        Map<String, Object> parameters = Map.of(
                "eventId", event.eventId(),
                "requestId", event.requestId(),
                "receivedAt", Timestamp.from(clock.instant()));
        int inboxInserted = jdbcTemplate.update("""
                INSERT INTO reservation_event_inbox(event_id, request_id, received_at)
                VALUES (:eventId, :requestId, :receivedAt)
                ON CONFLICT (event_id) DO NOTHING
                """, parameters);
        if (inboxInserted == 0) {
            return;
        }

        UUID orderId = UUID.nameUUIDFromBytes(event.eventId().getBytes(StandardCharsets.UTF_8));
        int orderInserted = jdbcTemplate.update("""
                INSERT INTO seckill_order(
                    id, request_id, user_id, product_id, quantity, status,
                    created_at, expires_at, version)
                VALUES (
                    :id, :requestId, :userId, :productId, :quantity, 'PENDING',
                    :createdAt, :expiresAt, 0)
                ON CONFLICT (request_id) DO NOTHING
                """, Map.of(
                "id", orderId,
                "requestId", event.requestId(),
                "userId", event.userId(),
                "productId", event.productId(),
                "quantity", event.quantity(),
                "createdAt", Timestamp.from(event.createdAt()),
                "expiresAt", Timestamp.from(event.expiresAt())));
        if (orderInserted == 0) {
            throw new IllegalStateException(
                    "Request ID already belongs to a different reservation event: " + event.requestId());
        }
    }
}
