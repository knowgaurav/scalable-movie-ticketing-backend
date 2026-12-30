package com.gaurav.ticketing.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic bookingConfirmedTopic(
            @Value("${app.kafka.topics.booking-confirmed:booking.confirmed}") String topicName
    ) {
        return TopicBuilder.name(topicName)
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    NewTopic bookingConfirmedDltTopic(
            @Value("${app.kafka.topics.booking-confirmed:booking.confirmed}") String topicName
    ) {
        return TopicBuilder.name(topicName + ".dlt")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    CommonErrorHandler kafkaErrorHandler(KafkaOperations<Object, Object> kafkaOperations) {
        var recoverer = new DeadLetterPublishingRecoverer(
                kafkaOperations,
                (record, ex) -> new TopicPartition(record.topic() + ".dlt", 0)
        );

        var backOff = new ExponentialBackOffWithMaxRetries(2);
        backOff.setInitialInterval(200L);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(1_000L);

        var errorHandler = new DefaultErrorHandler(recoverer, backOff);
        // Permanent contract/deserialization errors go straight to DLT without retries
        errorHandler.addNotRetryableExceptions(IllegalArgumentException.class);
        return errorHandler;
    }
}
