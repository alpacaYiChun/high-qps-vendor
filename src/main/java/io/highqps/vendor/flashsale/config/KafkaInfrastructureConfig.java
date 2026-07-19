package io.highqps.vendor.flashsale.config;

import io.highqps.vendor.flashsale.service.ReservationEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.util.backoff.ExponentialBackOffWithMaxRetries;

@Configuration
public class KafkaInfrastructureConfig {

    @Bean
    NewTopic reservationTopic(FlashSaleProperties properties) {
        return TopicBuilder.name(properties.messaging().reservationTopic())
                .partitions(properties.messaging().topicPartitions())
                .replicas(properties.messaging().replicationFactor())
                .config("min.insync.replicas", properties.messaging().replicationFactor() > 1 ? "2" : "1")
                .build();
    }

    @Bean
    NewTopic reservationDeadLetterTopic(FlashSaleProperties properties) {
        return TopicBuilder.name(properties.messaging().reservationDeadLetterTopic())
                .partitions(properties.messaging().topicPartitions())
                .replicas(properties.messaging().replicationFactor())
                .config("min.insync.replicas", properties.messaging().replicationFactor() > 1 ? "2" : "1")
                .build();
    }

    @Bean
    DefaultErrorHandler reservationConsumerErrorHandler(
            KafkaTemplate<String, ReservationEvent> kafkaTemplate,
            FlashSaleProperties properties) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> new TopicPartition(
                        properties.messaging().reservationDeadLetterTopic(), record.partition()));
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(6);
        backOff.setInitialInterval(250);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(10_000);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        return handler;
    }
}
