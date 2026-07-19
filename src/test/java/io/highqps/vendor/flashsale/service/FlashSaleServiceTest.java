package io.highqps.vendor.flashsale.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.service.RedisReservationGateway.Code;
import io.highqps.vendor.flashsale.service.RedisReservationGateway.ReservationResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FlashSaleServiceTest {

    private static final Instant NOW = Instant.parse("2026-07-18T12:00:00Z");

    @Mock
    RedisReservationGateway reservationGateway;

    @Mock
    RedisRateLimiter rateLimiter;

    @Mock
    ReservationEventPublisher eventPublisher;

    @Mock
    LocalAdmissionGate localAdmissionGate;

    @Mock
    SoldOutGate soldOutGate;

    FlashSaleService service;

    @BeforeEach
    void setUp() {
        FlashSaleProperties properties = new FlashSaleProperties(
                "vendor-flash-sale-2026", 64, Duration.ofMinutes(5), Duration.ofDays(7),
                Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofSeconds(30), Duration.ofSeconds(30),
                200, 10_000, Duration.ofSeconds(2), null, null, false);
        service = new FlashSaleService(
                reservationGateway, eventPublisher, rateLimiter, localAdmissionGate, soldOutGate,
                properties, Clock.fixed(NOW, ZoneOffset.UTC));
        when(rateLimiter.tryAcquire(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new RedisRateLimiter.Decision(true, 0));
        when(localAdmissionGate.tryAcquire(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new RedisRateLimiter.Decision(true, 0));
    }

    @Test
    void returnsAcceptedReservation() {
        when(reservationGateway.reserve(1001, "u1", "request-01", NOW))
                .thenReturn(new ReservationResult(
                        Code.RESERVED,
                        99,
                        NOW.plusSeconds(300),
                        ReservationEvent.create(
                                "vendor-flash-sale-2026", 1001, "u1", "request-01",
                                NOW, NOW.plusSeconds(300))));

        FlashSaleService.PurchaseAccepted result = service.purchase(1001, "u1", "request-01");

        assertThat(result.remainingStock()).isEqualTo(99);
        assertThat(result.idempotentReplay()).isFalse();
        verify(eventPublisher).publishAndAwaitBrokerAck(resultEvent());
    }

    @Test
    void mapsSoldOutResultToBusinessException() {
        when(reservationGateway.reserve(1001, "u1", "request-01", NOW))
                .thenReturn(new ReservationResult(Code.SOLD_OUT, 0, NOW.plusSeconds(300), null));

        assertThatThrownBy(() -> service.purchase(1001, "u1", "request-01"))
                .isInstanceOf(SoldOutException.class);
    }

    private ReservationEvent resultEvent() {
        return ReservationEvent.create(
                "vendor-flash-sale-2026", 1001, "u1", "request-01", NOW, NOW.plusSeconds(300));
    }
}
