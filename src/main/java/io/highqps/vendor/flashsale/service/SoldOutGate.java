package io.highqps.vendor.flashsale.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import org.springframework.stereotype.Component;

/**
 * Short-lived, per-instance negative cache. A stale entry may reject briefly after inventory is
 * returned, so the TTL is deliberately short. Redis remains the final inventory authority.
 */
@Component
public class SoldOutGate {

    private final Cache<Long, Boolean> soldOutProducts;

    public SoldOutGate(FlashSaleProperties properties) {
        soldOutProducts = Caffeine.newBuilder()
                .maximumSize(100_000)
                .expireAfterWrite(properties.soldOutCacheTtl())
                .build();
    }

    public boolean isKnownSoldOut(long productId) {
        return soldOutProducts.getIfPresent(productId) != null;
    }

    public void markSoldOut(long productId) {
        soldOutProducts.put(productId, Boolean.TRUE);
    }

    public void inventoryMayBeAvailable(long productId) {
        soldOutProducts.invalidate(productId);
    }
}
