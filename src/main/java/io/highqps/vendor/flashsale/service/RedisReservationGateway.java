package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.config.RedisKeys;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class RedisReservationGateway {

    private static final DefaultRedisScript<List> RESERVE_SCRIPT = new DefaultRedisScript<>("""
            local function key_type(key)
                local result = redis.call('TYPE', key)
                if type(result) == 'table' then return result['ok'] end
                return result
            end

            local stock_type = key_type(KEYS[1])
            local buyer_type = key_type(KEYS[2])
            local reservation_type = key_type(KEYS[3])
            local due_type = key_type(KEYS[4])
            local materialization_type = key_type(KEYS[5])
            if (stock_type ~= 'none' and stock_type ~= 'string') or
               (buyer_type ~= 'none' and buyer_type ~= 'string') or
               (reservation_type ~= 'none' and reservation_type ~= 'hash') or
               (due_type ~= 'none' and due_type ~= 'zset') or
               (materialization_type ~= 'none' and materialization_type ~= 'zset') then
                return {-4, -1, 0, 0}
            end

            local existing = redis.call('GET', KEYS[2])
            if existing then
                if existing == ARGV[3] then
                    return {2,
                        tonumber(redis.call('GET', KEYS[1]) or '-1'),
                        tonumber(redis.call('HGET', KEYS[3], 'expiresAtMs') or '0'),
                        tonumber(redis.call('HGET', KEYS[3], 'createdAtMs') or '0')}
                end
                return {-2, tonumber(redis.call('GET', KEYS[1]) or '-1'), 0, 0}
            end

            local stock = tonumber(redis.call('GET', KEYS[1]))
            if not stock then return {-3, -1, 0, 0} end
            if stock <= 0 then return {-1, 0, 0, 0} end

            local remaining = redis.call('DECR', KEYS[1])
            redis.call('SET', KEYS[2], ARGV[3], 'EX', ARGV[6])
            redis.call('HSET', KEYS[3],
                'eventId', ARGV[8] .. ':' .. ARGV[3],
                'schemaVersion', '1',
                'campaignId', ARGV[8],
                'productId', ARGV[1],
                'userId', ARGV[2],
                'requestId', ARGV[3],
                'quantity', '1',
                'createdAtMs', ARGV[4],
                'expiresAtMs', ARGV[5],
                'publicationState', 'RESERVED')
            redis.call('EXPIRE', KEYS[3], ARGV[6])
            redis.call('ZADD', KEYS[4], ARGV[7], ARGV[3])
            redis.call('ZADD', KEYS[5], ARGV[9], ARGV[3])
            return {1, remaining, tonumber(ARGV[5]), tonumber(ARGV[4])}
            """, List.class);

    private static final DefaultRedisScript<Long> MARK_PUBLISHED_SCRIPT = new DefaultRedisScript<>("""
            local existing = redis.call('HGET', KEYS[1], 'requestId')
            if existing == ARGV[1] then
                redis.call('HSET', KEYS[1], 'publicationState', 'PUBLISHED', 'publishedAtMs', ARGV[2])
                redis.call('ZREM', KEYS[2], ARGV[1])
                return 1
            end
            redis.call('ZREM', KEYS[2], ARGV[1])
            return 0
            """, Long.class);

    private static final DefaultRedisScript<Long> MARK_MATERIALIZED_SCRIPT = new DefaultRedisScript<>("""
            redis.call('ZREM', KEYS[1], ARGV[1])
            return 1
            """, Long.class);

    private static final DefaultRedisScript<List> CLAIM_SCRIPT = new DefaultRedisScript<>("""
            local ids = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1], 'LIMIT', 0, ARGV[3])
            for _, id in ipairs(ids) do
                redis.call('ZADD', KEYS[1], ARGV[2], id)
            end
            return ids
            """, List.class);

    private static final DefaultRedisScript<Long> RESTORE_SCRIPT = new DefaultRedisScript<>("""
            local existing = redis.call('GET', KEYS[2])
            if existing == ARGV[1] then
                redis.call('INCRBY', KEYS[1], ARGV[2])
                redis.call('DEL', KEYS[2])
                redis.call('DEL', KEYS[3])
                redis.call('ZREM', KEYS[4], ARGV[1])
                redis.call('ZREM', KEYS[5], ARGV[1])
                return 1
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final RedisKeys redisKeys;
    private final FlashSaleProperties properties;

    public RedisReservationGateway(
            StringRedisTemplate redisTemplate,
            RedisKeys redisKeys,
            FlashSaleProperties properties) {
        this.redisTemplate = redisTemplate;
        this.redisKeys = redisKeys;
        this.properties = properties;
    }

    public ReservationResult reserve(long productId, String userId, String requestId, Instant now) {
        Instant expiresAt = now.plus(properties.paymentTimeout());
        int partition = redisKeys.partition(productId);
        long publicationDueAt = now.plus(properties.publicationRecoveryDelay()).toEpochMilli();
        long materializationDueAt = now.plus(properties.materializationRecoveryDelay()).toEpochMilli();
        List<?> result = redisTemplate.execute(
                RESERVE_SCRIPT,
                List.of(
                        redisKeys.stock(productId),
                        redisKeys.buyer(productId, userId),
                        redisKeys.reservation(productId, requestId),
                        redisKeys.unpublishedReservations(partition),
                        redisKeys.unmaterializedReservations(partition)),
                Long.toString(productId),
                userId,
                requestId,
                Long.toString(now.toEpochMilli()),
                Long.toString(expiresAt.toEpochMilli()),
                Long.toString(properties.buyerMarkerTtl().toSeconds()),
                Long.toString(publicationDueAt),
                properties.campaignId(),
                Long.toString(materializationDueAt));

        if (result == null || result.size() < 4) {
            throw new IllegalStateException("Redis reservation script returned no result");
        }
        Code code = Code.from(asLong(result.get(0)));
        long returnedExpiry = asLong(result.get(2));
        long returnedCreatedAt = asLong(result.get(3));
        Instant effectiveExpiry = returnedExpiry > 0 ? Instant.ofEpochMilli(returnedExpiry) : expiresAt;
        Instant effectiveCreatedAt = returnedCreatedAt > 0 ? Instant.ofEpochMilli(returnedCreatedAt) : now;
        ReservationEvent event = code == Code.RESERVED || code == Code.IDEMPOTENT_REPLAY
                ? ReservationEvent.create(
                        properties.campaignId(), productId, userId, requestId,
                        effectiveCreatedAt, effectiveExpiry)
                : null;
        return new ReservationResult(code, asLong(result.get(1)), effectiveExpiry, event);
    }

    public void markPublished(ReservationEvent event, Instant now) {
        int partition = redisKeys.partition(event.productId());
        redisTemplate.execute(
                MARK_PUBLISHED_SCRIPT,
                List.of(
                        redisKeys.reservation(event.productId(), event.requestId()),
                        redisKeys.unpublishedReservations(partition)),
                event.requestId(),
                Long.toString(now.toEpochMilli()));
    }

    public boolean matchesExistingReservation(long productId, String userId, String requestId) {
        String existing = redisTemplate.opsForValue().get(redisKeys.buyer(productId, userId));
        return requestId.equals(existing);
    }

    public void markMaterialized(ReservationEvent event) {
        int partition = redisKeys.partition(event.productId());
        redisTemplate.execute(
                MARK_MATERIALIZED_SCRIPT,
                List.of(redisKeys.unmaterializedReservations(partition)),
                event.requestId());
    }

    public List<String> claimUnpublished(int partition, Instant now) {
        return claimDue(redisKeys.unpublishedReservations(partition), now);
    }

    public List<String> claimUnmaterialized(int partition, Instant now) {
        return claimDue(redisKeys.unmaterializedReservations(partition), now);
    }

    private List<String> claimDue(String key, Instant now) {
        List<?> result = redisTemplate.execute(
                CLAIM_SCRIPT,
                List.of(key),
                Long.toString(now.toEpochMilli()),
                Long.toString(now.plus(properties.publicationLease()).toEpochMilli()),
                Integer.toString(properties.publicationBatchSize()));
        if (result == null || result.isEmpty()) {
            return List.of();
        }
        List<String> requestIds = new ArrayList<>(result.size());
        result.forEach(value -> requestIds.add(value.toString()));
        return requestIds;
    }

    public Optional<ReservationEvent> findReservation(int partition, String requestId) {
        Map<Object, Object> values = redisTemplate.opsForHash()
                .entries(redisKeys.reservationForPartition(partition, requestId));
        if (values.isEmpty()) {
            redisTemplate.opsForZSet().remove(redisKeys.unpublishedReservations(partition), requestId);
            redisTemplate.opsForZSet().remove(redisKeys.unmaterializedReservations(partition), requestId);
            return Optional.empty();
        }
        return Optional.of(new ReservationEvent(
                required(values, "eventId"),
                Integer.parseInt(required(values, "schemaVersion")),
                required(values, "campaignId"),
                Long.parseLong(required(values, "productId")),
                required(values, "userId"),
                required(values, "requestId"),
                Integer.parseInt(required(values, "quantity")),
                Instant.ofEpochMilli(Long.parseLong(required(values, "createdAtMs"))),
                Instant.ofEpochMilli(Long.parseLong(required(values, "expiresAtMs")))));
    }

    public boolean restore(long productId, String userId, String requestId, int quantity) {
        int partition = redisKeys.partition(productId);
        Long result = redisTemplate.execute(
                RESTORE_SCRIPT,
                List.of(
                        redisKeys.stock(productId),
                        redisKeys.buyer(productId, userId),
                        redisKeys.reservation(productId, requestId),
                        redisKeys.unpublishedReservations(partition),
                        redisKeys.unmaterializedReservations(partition)),
                requestId,
                Integer.toString(quantity));
        return result != null && result == 1;
    }

    public long unpublishedCount(int partition) {
        Long size = redisTemplate.opsForZSet().zCard(redisKeys.unpublishedReservations(partition));
        return size == null ? 0 : size;
    }

    public long unmaterializedCount(int partition) {
        Long size = redisTemplate.opsForZSet().zCard(redisKeys.unmaterializedReservations(partition));
        return size == null ? 0 : size;
    }

    private String required(Map<Object, Object> values, String field) {
        Object value = values.get(field);
        if (value == null) {
            throw new IllegalStateException("Reservation is missing field " + field);
        }
        return value.toString();
    }

    private long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : Long.parseLong(value.toString());
    }

    public record ReservationResult(
            Code code,
            long remainingStock,
            Instant expiresAt,
            ReservationEvent event) {
    }

    public enum Code {
        RESERVED(1),
        IDEMPOTENT_REPLAY(2),
        SOLD_OUT(-1),
        DUPLICATE_USER(-2),
        NOT_INITIALIZED(-3),
        CORRUPT_KEYSPACE(-4);

        private final long redisCode;

        Code(long redisCode) {
            this.redisCode = redisCode;
        }

        static Code from(long code) {
            for (Code value : values()) {
                if (value.redisCode == code) {
                    return value;
                }
            }
            throw new IllegalArgumentException("Unknown reservation result code: " + code);
        }
    }
}
