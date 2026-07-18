package io.highqps.vendor.flashsale.config;

import org.springframework.stereotype.Component;

@Component
public class RedisKeys {

    private final String campaignTag;

    public RedisKeys(FlashSaleProperties properties) {
        this.campaignTag = "{" + properties.campaignId() + "}";
    }

    public String stock(long productId) {
        return "flash-sale:" + campaignTag + ":stock:" + productId;
    }

    public String buyer(long productId, String userId) {
        return "flash-sale:" + campaignTag + ":buyer:" + productId + ":" + userId;
    }

    public String orderStream() {
        return "flash-sale:" + campaignTag + ":order-events";
    }

    public String rateLimit(String scope, String opaqueIdentity) {
        return "flash-sale:rate:" + scope + ":" + opaqueIdentity;
    }
}
