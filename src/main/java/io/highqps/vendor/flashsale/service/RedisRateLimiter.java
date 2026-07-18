package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties.Bucket;
import io.highqps.vendor.flashsale.config.RedisKeys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Service
public class RedisRateLimiter {

    private static final DefaultRedisScript<List> TOKEN_BUCKET_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('TIME')
            local now_ms = current[1] * 1000 + math.floor(current[2] / 1000)
            local capacity = tonumber(ARGV[1])
            local refill_per_ms = tonumber(ARGV[2]) / 1000
            local cost = tonumber(ARGV[3])

            local values = redis.call('HMGET', KEYS[1], 'tokens', 'last_ms')
            local tokens = tonumber(values[1]) or capacity
            local last_ms = tonumber(values[2]) or now_ms
            local elapsed = math.max(0, now_ms - last_ms)
            tokens = math.min(capacity, tokens + elapsed * refill_per_ms)

            local allowed = 0
            local retry_ms = 0
            if tokens >= cost then
                allowed = 1
                tokens = tokens - cost
            else
                retry_ms = math.ceil((cost - tokens) / refill_per_ms)
            end

            redis.call('HSET', KEYS[1], 'tokens', tokens, 'last_ms', now_ms)
            local ttl_ms = math.ceil((capacity / refill_per_ms) * 2)
            redis.call('PEXPIRE', KEYS[1], ttl_ms)
            return {allowed, math.floor(tokens * 1000), retry_ms}
            """, List.class);

    private final StringRedisTemplate redisTemplate;
    private final RedisKeys redisKeys;

    public RedisRateLimiter(StringRedisTemplate redisTemplate, RedisKeys redisKeys) {
        this.redisTemplate = redisTemplate;
        this.redisKeys = redisKeys;
    }

    public Decision tryAcquire(String scope, String identity, Bucket bucket) {
        String key = redisKeys.rateLimit(scope, sha256(identity));
        List<?> result = redisTemplate.execute(
                TOKEN_BUCKET_SCRIPT,
                List.of(key),
                Integer.toString(bucket.capacity()),
                Double.toString(bucket.refillPerSecond()),
                "1");
        if (result == null || result.size() < 3) {
            throw new IllegalStateException("Redis rate limiter returned no decision");
        }
        boolean allowed = asLong(result.get(0)) == 1;
        long retryAfterMillis = asLong(result.get(2));
        return new Decision(allowed, retryAfterMillis);
    }

    private long asLong(Object value) {
        return value instanceof Number number ? number.longValue() : Long.parseLong(value.toString());
    }

    private String sha256(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash, 0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    public record Decision(boolean allowed, long retryAfterMillis) {
    }
}
