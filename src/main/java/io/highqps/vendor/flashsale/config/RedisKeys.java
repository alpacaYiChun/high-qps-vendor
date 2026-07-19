package io.highqps.vendor.flashsale.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

@Component
public class RedisKeys {

    private final String campaignId;
    private final int partitionCount;

    public RedisKeys(FlashSaleProperties properties) {
        this.campaignId = properties.campaignId();
        this.partitionCount = properties.redisPartitionCount();
    }

    public String stock(long productId) {
        return prefix(partition(productId)) + ":stock:" + productId;
    }

    public String buyer(long productId, String userId) {
        return prefix(partition(productId)) + ":buyer:" + productId + ":" + opaque(userId);
    }

    public String reservation(long productId, String requestId) {
        return reservationForPartition(partition(productId), requestId);
    }

    public String reservationForPartition(int partition, String requestId) {
        return prefix(partition) + ":reservation:" + requestId;
    }

    public String unpublishedReservations(int partition) {
        return prefix(partition) + ":unpublished-reservations";
    }

    public String unmaterializedReservations(int partition) {
        return prefix(partition) + ":unmaterialized-reservations";
    }

    public String rateLimit(String scope, String opaqueIdentity) {
        return "flash-sale:rate:" + scope + ":" + opaqueIdentity;
    }

    public int partition(long productId) {
        return Math.floorMod(Long.hashCode(productId), partitionCount);
    }

    private String prefix(int partition) {
        return "flash-sale:{" + campaignId + ":p" + partition + "}";
    }

    private String opaque(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
