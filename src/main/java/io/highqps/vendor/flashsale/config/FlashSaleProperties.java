package io.highqps.vendor.flashsale.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "flash-sale")
public record FlashSaleProperties(
        String campaignId,
        int redisPartitionCount,
        Duration paymentTimeout,
        Duration buyerMarkerTtl,
        Duration publicationTimeout,
        Duration publicationRecoveryDelay,
        Duration materializationRecoveryDelay,
        Duration publicationLease,
        int publicationBatchSize,
        int localLimiterMaximumEntries,
        Duration soldOutCacheTtl,
        Messaging messaging,
        RateLimit rateLimit,
        boolean trustForwardHeaders) {

    public FlashSaleProperties {
        campaignId = campaignId == null ? "vendor-flash-sale-2026" : campaignId;
        if (campaignId.length() > 64 || campaignId.indexOf('{') >= 0 || campaignId.indexOf('}') >= 0) {
            throw new IllegalArgumentException("Campaign ID must be at most 64 characters and cannot contain braces");
        }
        redisPartitionCount = redisPartitionCount <= 0 ? 64 : redisPartitionCount;
        paymentTimeout = paymentTimeout == null ? Duration.ofMinutes(5) : paymentTimeout;
        buyerMarkerTtl = buyerMarkerTtl == null ? Duration.ofDays(7) : buyerMarkerTtl;
        publicationTimeout = publicationTimeout == null ? Duration.ofSeconds(2) : publicationTimeout;
        publicationRecoveryDelay = publicationRecoveryDelay == null
                ? Duration.ofSeconds(5) : publicationRecoveryDelay;
        materializationRecoveryDelay = materializationRecoveryDelay == null
                ? Duration.ofSeconds(30) : materializationRecoveryDelay;
        publicationLease = publicationLease == null ? Duration.ofSeconds(30) : publicationLease;
        publicationBatchSize = publicationBatchSize <= 0 ? 200 : publicationBatchSize;
        localLimiterMaximumEntries = localLimiterMaximumEntries <= 0 ? 500_000 : localLimiterMaximumEntries;
        soldOutCacheTtl = soldOutCacheTtl == null ? Duration.ofSeconds(2) : soldOutCacheTtl;
        messaging = messaging == null ? new Messaging(null, null, 48, (short) 1, 8) : messaging;
        rateLimit = rateLimit == null ? new RateLimit(null, null, null, null, null) : rateLimit;
    }

    public record Messaging(
            String reservationTopic,
            String reservationDeadLetterTopic,
            int topicPartitions,
            short replicationFactor,
            int consumerConcurrency) {

        public Messaging {
            reservationTopic = reservationTopic == null
                    ? "vendor.flash-sale.reservation.v1" : reservationTopic;
            reservationDeadLetterTopic = reservationDeadLetterTopic == null
                    ? "vendor.flash-sale.reservation.dlt.v1" : reservationDeadLetterTopic;
            topicPartitions = topicPartitions <= 0 ? 48 : topicPartitions;
            replicationFactor = replicationFactor <= 0 ? 1 : replicationFactor;
            consumerConcurrency = consumerConcurrency <= 0 ? 8 : consumerConcurrency;
        }
    }

    public record RateLimit(
            Bucket localIp,
            Bucket distributedIp,
            Bucket localProduct,
            Bucket user,
            Bucket userProduct) {

        public RateLimit {
            localIp = localIp == null ? new Bucket(20, 10.0) : localIp;
            distributedIp = distributedIp == null ? new Bucket(60, 30.0) : distributedIp;
            localProduct = localProduct == null ? new Bucket(20_000, 10_000.0) : localProduct;
            user = user == null ? new Bucket(10, 5.0) : user;
            userProduct = userProduct == null ? new Bucket(2, 0.5) : userProduct;
        }
    }

    public record Bucket(int capacity, double refillPerSecond) {

        public Bucket {
            if (capacity <= 0 || refillPerSecond <= 0) {
                throw new IllegalArgumentException("Rate-limit capacity and refill rate must be positive");
            }
        }
    }
}
