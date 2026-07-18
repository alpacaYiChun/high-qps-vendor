package com.example.miaosha.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.miaosha.config.FlashSaleProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

    @Test
    void ignoresSpoofableForwardedHeaderByDefault() {
        FlashSaleProperties properties = new FlashSaleProperties(
                "demo", Duration.ofMinutes(5), Duration.ofDays(7), "group", null, false);
        ClientIpResolver resolver = new ClientIpResolver(properties);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.7");
        request.addHeader("X-Forwarded-For", "203.0.113.5");

        assertThat(resolver.resolve(request)).isEqualTo("10.0.0.7");
    }
}
