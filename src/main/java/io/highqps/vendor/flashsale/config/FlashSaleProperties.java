package io.highqps.vendor.flashsale.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "flash-sale")
public record FlashSaleProperties(
        String campaignId,
        Duration paymentTimeout,
        Duration buyerMarkerTtl,
        String streamGroup,
        RateLimit rateLimit,
        boolean trustForwardHeaders) {

    public FlashSaleProperties {
        campaignId = campaignId == null ? "vendor-flash-sale-2026" : campaignId;
        paymentTimeout = paymentTimeout == null ? Duration.ofMinutes(5) : paymentTimeout;
        buyerMarkerTtl = buyerMarkerTtl == null ? Duration.ofDays(7) : buyerMarkerTtl;
        streamGroup = streamGroup == null ? "order-creators" : streamGroup;
        rateLimit = rateLimit == null ? new RateLimit(null, null, null) : rateLimit;
    }

    public record RateLimit(Bucket ip, Bucket user, Bucket product) {
        public RateLimit {
            ip = ip == null ? new Bucket(30, 10.0) : ip;
            user = user == null ? new Bucket(10, 5.0) : user;
            product = product == null ? new Bucket(2, 0.5) : product;
        }
    }

    public record Bucket(int capacity, double refillPerSecond) {
    }
}
