package io.highqps.vendor.flashsale.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class LocalAdmissionGateTest {

    @Test
    void rejectsBurstBeyondLocalCapacity() {
        LocalAdmissionGate gate = new LocalAdmissionGate(properties());
        FlashSaleProperties.Bucket policy = new FlashSaleProperties.Bucket(2, 0.1);

        assertThat(gate.tryAcquire("product", "1001", policy).allowed()).isTrue();
        assertThat(gate.tryAcquire("product", "1001", policy).allowed()).isTrue();
        RedisRateLimiter.Decision rejected = gate.tryAcquire("product", "1001", policy);

        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfterMillis()).isPositive();
    }

    private FlashSaleProperties properties() {
        return new FlashSaleProperties(
                "vendor-flash-sale-2026", 64, Duration.ofMinutes(5), Duration.ofDays(7),
                Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofSeconds(30), 200, 10_000, Duration.ofSeconds(2), null, null, false);
    }
}
