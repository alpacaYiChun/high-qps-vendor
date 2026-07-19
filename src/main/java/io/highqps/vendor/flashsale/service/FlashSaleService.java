package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.service.RedisReservationGateway.ReservationResult;
import java.time.Clock;
import java.time.Instant;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

@Service
public class FlashSaleService {

    private final RedisReservationGateway reservationGateway;
    private final ReservationEventPublisher eventPublisher;
    private final RedisRateLimiter rateLimiter;
    private final LocalAdmissionGate localAdmissionGate;
    private final SoldOutGate soldOutGate;
    private final FlashSaleProperties properties;
    private final Clock clock;

    public FlashSaleService(
            RedisReservationGateway reservationGateway,
            ReservationEventPublisher eventPublisher,
            RedisRateLimiter rateLimiter,
            LocalAdmissionGate localAdmissionGate,
            SoldOutGate soldOutGate,
            FlashSaleProperties properties,
            Clock clock) {
        this.reservationGateway = reservationGateway;
        this.eventPublisher = eventPublisher;
        this.rateLimiter = rateLimiter;
        this.localAdmissionGate = localAdmissionGate;
        this.soldOutGate = soldOutGate;
        this.properties = properties;
        this.clock = clock;
    }

    public PurchaseAccepted purchase(long productId, String userId, String requestId) {
        enforceLocal("product", Long.toString(productId), properties.rateLimit().localProduct());

        try {
            return reserveAndPublish(productId, userId, requestId);
        } catch (DataAccessException exception) {
            throw new InventoryUnavailableException(exception);
        }
    }

    private PurchaseAccepted reserveAndPublish(long productId, String userId, String requestId) {
        if (soldOutGate.isKnownSoldOut(productId)
                && !reservationGateway.matchesExistingReservation(productId, userId, requestId)) {
            throw new SoldOutException();
        }

        enforce("user", userId, properties.rateLimit().user());
        enforce("user-product", userId + ":" + productId, properties.rateLimit().userProduct());

        Instant now = clock.instant();
        ReservationResult result = reservationGateway.reserve(productId, userId, requestId, now);
        return switch (result.code()) {
            case RESERVED -> accepted(result, false);
            case IDEMPOTENT_REPLAY -> accepted(result, true);
            case SOLD_OUT -> {
                soldOutGate.markSoldOut(productId);
                throw new SoldOutException();
            }
            case DUPLICATE_USER -> throw new DuplicatePurchaseException();
            case NOT_INITIALIZED, CORRUPT_KEYSPACE -> throw new InventoryUnavailableException();
        };
    }

    private PurchaseAccepted accepted(ReservationResult result, boolean replay) {
        eventPublisher.publishAndAwaitBrokerAck(result.event());
        return new PurchaseAccepted(
                result.event().requestId(), result.remainingStock(), result.expiresAt(), replay);
    }

    private void enforce(String scope, String identity, FlashSaleProperties.Bucket bucket) {
        RedisRateLimiter.Decision decision = rateLimiter.tryAcquire(scope, identity, bucket);
        if (!decision.allowed()) {
            throw new RateLimitExceededException(decision.retryAfterMillis());
        }
    }

    private void enforceLocal(String scope, String identity, FlashSaleProperties.Bucket bucket) {
        RedisRateLimiter.Decision decision = localAdmissionGate.tryAcquire(scope, identity, bucket);
        if (!decision.allowed()) {
            throw new RateLimitExceededException(decision.retryAfterMillis());
        }
    }

    public record PurchaseAccepted(
            String requestId, long remainingStock, Instant paymentDeadline, boolean idempotentReplay) {
    }
}
