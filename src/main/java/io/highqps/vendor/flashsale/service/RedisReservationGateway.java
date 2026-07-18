package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.config.RedisKeys;
import java.time.Instant;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class RedisReservationGateway {

    private static final DefaultRedisScript<List> RESERVE_SCRIPT = new DefaultRedisScript<>("""
            local existing = redis.call('HGET', KEYS[2], 'requestId')
            if existing then
                if existing == ARGV[3] then
                    return {2, tonumber(redis.call('GET', KEYS[1]) or '-1'),
                        tonumber(redis.call('HGET', KEYS[2], 'expiresAtMs') or '0')}
                end
                return {-2, tonumber(redis.call('GET', KEYS[1]) or '-1'), 0}
            end

            local stock = tonumber(redis.call('GET', KEYS[1]))
            if not stock then
                return {-3, -1, 0}
            end
            if stock <= 0 then
                return {-1, 0, 0}
            end

            local remaining = redis.call('DECR', KEYS[1])
            redis.call('HSET', KEYS[2], 'requestId', ARGV[3], 'expiresAtMs', ARGV[5])
            redis.call('EXPIRE', KEYS[2], ARGV[6])
            redis.call('XADD', KEYS[3], '*',
                'eventType', 'ORDER_RESERVED',
                'productId', ARGV[1],
                'userId', ARGV[2],
                'requestId', ARGV[3],
                'createdAtMs', ARGV[4],
                'expiresAtMs', ARGV[5],
                'quantity', '1')
            return {1, remaining, tonumber(ARGV[5])}
            """, List.class);

    private static final DefaultRedisScript<Long> RESTORE_SCRIPT = new DefaultRedisScript<>("""
            local existing = redis.call('HGET', KEYS[2], 'requestId')
            if existing == ARGV[1] then
                redis.call('INCRBY', KEYS[1], ARGV[2])
                redis.call('DEL', KEYS[2])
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
        List<?> result = redisTemplate.execute(
                RESERVE_SCRIPT,
                List.of(redisKeys.stock(productId), redisKeys.buyer(productId, userId), redisKeys.orderStream()),
                Long.toString(productId),
                userId,
                requestId,
                Long.toString(now.toEpochMilli()),
                Long.toString(expiresAt.toEpochMilli()),
                Long.toString(properties.buyerMarkerTtl().toSeconds()));

        if (result == null || result.size() < 3) {
            throw new IllegalStateException("Redis reservation script returned no result");
        }
        long returnedExpiry = asLong(result.get(2));
        Instant effectiveExpiry = returnedExpiry > 0 ? Instant.ofEpochMilli(returnedExpiry) : expiresAt;
        return new ReservationResult(Code.from(asLong(result.get(0))), asLong(result.get(1)), effectiveExpiry);
    }

    public boolean restore(long productId, String userId, String requestId, int quantity) {
        Long result = redisTemplate.execute(
                RESTORE_SCRIPT,
                List.of(redisKeys.stock(productId), redisKeys.buyer(productId, userId)),
                requestId,
                Integer.toString(quantity));
        return result != null && result == 1;
    }

    private long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : Long.parseLong(value.toString());
    }

    public record ReservationResult(Code code, long remainingStock, Instant expiresAt) {
    }

    public enum Code {
        RESERVED(1), IDEMPOTENT_REPLAY(2), SOLD_OUT(-1), DUPLICATE_USER(-2), NOT_INITIALIZED(-3);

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
