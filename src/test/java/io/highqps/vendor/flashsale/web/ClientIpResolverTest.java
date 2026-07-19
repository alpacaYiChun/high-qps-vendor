package io.highqps.vendor.flashsale.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

    @Test
    void ignoresSpoofableForwardedHeaderByDefault() {
        FlashSaleProperties properties = new FlashSaleProperties(
                "vendor-flash-sale-2026", 64, Duration.ofMinutes(5), Duration.ofDays(7),
                Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofSeconds(30), Duration.ofSeconds(30),
                200, 10_000, Duration.ofSeconds(2), null, null, false);
        ClientIpResolver resolver = new ClientIpResolver(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.7");
        request.addHeader("X-Forwarded-For", "203.0.113.5");

        assertThat(resolver.resolve(request)).isEqualTo("10.0.0.7");
    }
}
