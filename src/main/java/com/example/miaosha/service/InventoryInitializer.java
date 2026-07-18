package com.example.miaosha.service;

import com.example.miaosha.config.RedisKeys;
import com.example.miaosha.domain.OrderStatus;
import com.example.miaosha.repository.FlashSaleProductRepository;
import com.example.miaosha.repository.SeckillOrderRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class InventoryInitializer {

    private static final Logger log = LoggerFactory.getLogger(InventoryInitializer.class);

    private final FlashSaleProductRepository productRepository;
    private final SeckillOrderRepository orderRepository;
    private final StringRedisTemplate redisTemplate;
    private final RedisKeys redisKeys;

    public InventoryInitializer(
            FlashSaleProductRepository productRepository,
            SeckillOrderRepository orderRepository,
            StringRedisTemplate redisTemplate,
            RedisKeys redisKeys) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.redisTemplate = redisTemplate;
        this.redisKeys = redisKeys;
    }

    @EventListener(ApplicationReadyEvent.class)
    void initializeMissingStockKeys() {
        productRepository.findAll().forEach(product -> {
            long reserved = orderRepository.reservedQuantity(
                    product.getId(), List.of(OrderStatus.PENDING, OrderStatus.PAID));
            long available = Math.max(0, product.getTotalStock() - reserved);
            Boolean initialized = redisTemplate.opsForValue().setIfAbsent(
                    redisKeys.stock(product.getId()), Long.toString(available));
            if (Boolean.TRUE.equals(initialized)) {
                log.info("Initialized Redis stock for product {} to {}", product.getId(), available);
            }
        });
    }
}
