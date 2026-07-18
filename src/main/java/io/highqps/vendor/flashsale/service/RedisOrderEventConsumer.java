package io.highqps.vendor.flashsale.service;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.config.RedisKeys;
import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.domain.Range;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RedisOrderEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(RedisOrderEventConsumer.class);

    private final StringRedisTemplate redisTemplate;
    private final RedisKeys redisKeys;
    private final FlashSaleProperties properties;
    private final OrderCreationService orderCreationService;
    private final String consumerName;

    public RedisOrderEventConsumer(
            StringRedisTemplate redisTemplate,
            RedisKeys redisKeys,
            FlashSaleProperties properties,
            OrderCreationService orderCreationService) {
        this.redisTemplate = redisTemplate;
        this.redisKeys = redisKeys;
        this.properties = properties;
        this.orderCreationService = orderCreationService;
        String instance = System.getenv().getOrDefault("HOSTNAME", "local");
        this.consumerName = instance + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @PostConstruct
    void createConsumerGroup() {
        try {
            redisTemplate.execute((RedisCallback<Object>) connection -> connection.execute(
                    "XGROUP",
                    bytes("CREATE"),
                    bytes(redisKeys.orderStream()),
                    bytes(properties.streamGroup()),
                    bytes("0-0"),
                    bytes("MKSTREAM")));
        } catch (DataAccessException exception) {
            if (exception.getMessage() == null || !exception.getMessage().contains("BUSYGROUP")) {
                throw exception;
            }
        }
    }

    @Scheduled(fixedDelayString = "${flash-sale.consumer-poll-delay:100}")
    void consume() {
        List<MapRecord<String, Object, Object>> records = redisTemplate.opsForStream().read(
                Consumer.from(properties.streamGroup(), consumerName),
                StreamReadOptions.empty().count(50).block(Duration.ofSeconds(1)),
                StreamOffset.create(redisKeys.orderStream(), ReadOffset.lastConsumed()));
        if (records == null) {
            return;
        }
        records.forEach(this::process);
    }

    @Scheduled(fixedDelayString = "${flash-sale.pending-recovery-delay:30000}")
    void recoverPendingFromDeadConsumers() {
        PendingMessages pending = redisTemplate.opsForStream().pending(
                redisKeys.orderStream(),
                properties.streamGroup(),
                Range.unbounded(),
                100,
                Duration.ofSeconds(60));
        List<RecordId> ids = pending.stream().map(PendingMessage::getId).toList();
        if (ids.isEmpty()) {
            return;
        }
        List<MapRecord<String, Object, Object>> claimed = redisTemplate.opsForStream().claim(
                redisKeys.orderStream(),
                properties.streamGroup(),
                consumerName,
                Duration.ofSeconds(60),
                ids.toArray(RecordId[]::new));
        claimed.forEach(this::process);
    }

    private void process(MapRecord<String, Object, Object> record) {
        try {
            OrderEvent event = OrderEvent.from(record.getValue());
            orderCreationService.createIdempotently(event);
            redisTemplate.opsForStream().acknowledge(
                    redisKeys.orderStream(), properties.streamGroup(), record.getId());
        } catch (Exception exception) {
            log.error("Order event {} failed and remains pending", record.getId(), exception);
        }
    }

    private byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

}
