package io.highqps.vendor.flashsale.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.config.FlashSaleProperties.Bucket;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Per-instance load shedding. This is intentionally not a correctness boundary: it protects
 * Redis and the application during a burst, while distributed limits enforce account policy.
 */
@Component
public class LocalAdmissionGate {

    private final Cache<String, LocalBucket> buckets;

    public LocalAdmissionGate(FlashSaleProperties properties) {
        this.buckets = Caffeine.newBuilder()
                .maximumSize(properties.localLimiterMaximumEntries())
                .expireAfterAccess(Duration.ofMinutes(10))
                .build();
    }

    public RedisRateLimiter.Decision tryAcquire(String scope, String identity, Bucket policy) {
        LocalBucket bucket = buckets.get(scope + ':' + identity, ignored -> new LocalBucket(policy));
        return bucket.tryAcquire(policy, System.nanoTime());
    }

    private static final class LocalBucket {

        private double tokens;
        private long lastRefillNanos;

        private LocalBucket(Bucket policy) {
            this.tokens = policy.capacity();
            this.lastRefillNanos = System.nanoTime();
        }

        private synchronized RedisRateLimiter.Decision tryAcquire(Bucket policy, long nowNanos) {
            long elapsedNanos = Math.max(0, nowNanos - lastRefillNanos);
            double refilled = elapsedNanos / 1_000_000_000.0 * policy.refillPerSecond();
            tokens = Math.min(policy.capacity(), tokens + refilled);
            lastRefillNanos = nowNanos;
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return new RedisRateLimiter.Decision(true, 0);
            }
            long retryMillis = Math.max(1,
                    (long) Math.ceil((1.0 - tokens) / policy.refillPerSecond() * 1_000));
            return new RedisRateLimiter.Decision(false, retryMillis);
        }
    }
}
