package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.service.RedisReservationGateway.ReservationResult;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;

@Service
public class FlashSaleService {

    private final RedisReservationGateway reservationGateway;
    private final RedisRateLimiter rateLimiter;
    private final FlashSaleProperties properties;
    private final Clock clock;

    public FlashSaleService(
            RedisReservationGateway reservationGateway,
            RedisRateLimiter rateLimiter,
            FlashSaleProperties properties,
            Clock clock) {
        this.reservationGateway = reservationGateway;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.clock = clock;
    }

    public PurchaseAccepted purchase(long productId, String userId, String requestId) {
        enforce("user", userId, properties.rateLimit().user());
        enforce("product", userId + ":" + productId, properties.rateLimit().product());

        Instant now = clock.instant();
        ReservationResult result = reservationGateway.reserve(productId, userId, requestId, now);
        return switch (result.code()) {
            case RESERVED -> new PurchaseAccepted(requestId, result.remainingStock(), result.expiresAt(), false);
            case IDEMPOTENT_REPLAY -> new PurchaseAccepted(requestId, result.remainingStock(), result.expiresAt(), true);
            case SOLD_OUT -> throw new SoldOutException();
            case DUPLICATE_USER -> throw new DuplicatePurchaseException();
            case NOT_INITIALIZED -> throw new InventoryUnavailableException();
        };
    }

    private void enforce(String scope, String identity, FlashSaleProperties.Bucket bucket) {
        RedisRateLimiter.Decision decision = rateLimiter.tryAcquire(scope, identity, bucket);
        if (!decision.allowed()) {
            throw new RateLimitExceededException(decision.retryAfterMillis());
        }
    }

    public record PurchaseAccepted(
            String requestId, long remainingStock, Instant paymentDeadline, boolean idempotentReplay) {
    }
}
