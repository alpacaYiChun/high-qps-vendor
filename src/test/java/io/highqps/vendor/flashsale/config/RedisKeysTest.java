package io.highqps.vendor.flashsale.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RedisKeysTest {

    @Test
    void reservationKeysForOneProductShareAClusterHashTag() {
        RedisKeys keys = new RedisKeys(properties());

        String stock = keys.stock(1001);
        String buyer = keys.buyer(1001, "buyer-42");
        String reservation = keys.reservation(1001, "request-0001");
        String unpublished = keys.unpublishedReservations(keys.partition(1001));

        String hashTag = hashTag(stock);
        assertThat(hashTag(buyer)).isEqualTo(hashTag);
        assertThat(hashTag(reservation)).isEqualTo(hashTag);
        assertThat(hashTag(unpublished)).isEqualTo(hashTag);
        assertThat(buyer).doesNotContain("buyer-42");
    }

    @Test
    void catalogProductsCanSpreadAcrossLogicalPartitions() {
        RedisKeys keys = new RedisKeys(properties());

        assertThat(keys.partition(1001)).isNotEqualTo(keys.partition(1002));
        assertThat(hashTag(keys.stock(1001))).isNotEqualTo(hashTag(keys.stock(1002)));
    }

    private FlashSaleProperties properties() {
        return new FlashSaleProperties(
                "vendor-flash-sale-2026", 64, Duration.ofMinutes(5), Duration.ofDays(7),
                Duration.ofSeconds(2), Duration.ofSeconds(5), Duration.ofSeconds(30),
                Duration.ofSeconds(30), 200, 10_000, Duration.ofSeconds(2), null, null, false);
    }

    private String hashTag(String key) {
        return key.substring(key.indexOf('{') + 1, key.indexOf('}'));
    }
}
