package com.payflow.kafka;

import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.repository.KafkaEventLogRepository;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.util.backoff.FixedBackOff;

import java.time.Instant;

@Configuration
@Profile("!local & !test")
public class KafkaConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConfig.class);

    @Value("${payflow.kafka.topics.payment-events:payflow.payment.events}")
    private String paymentEventsTopic;

    @Value("${payflow.kafka.topics.payment-events-dlq:payflow.payment.events.dlq}")
    private String paymentEventsDlqTopic;

    @Value("${payflow.kafka.retry.max-attempts:3}")
    private long maxAttempts;

    @Value("${payflow.kafka.retry.backoff-ms:500}")
    private long backoffMs;

    @Bean
    public NewTopic paymentEventsTopic() {
        return TopicBuilder.name(paymentEventsTopic).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic paymentEventsDlqTopic() {
        return TopicBuilder.name(paymentEventsDlqTopic).partitions(1).replicas(1).build();
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            KafkaEventLogRepository eventLogRepository) {

        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, ex) -> new TopicPartition(paymentEventsDlqTopic, 0)
        );

        // FixedBackOff(interval, maxRetries): 2 retries after initial attempt = 3 total attempts
        long retries = Math.max(1, maxAttempts - 1);
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(backoffMs, retries));

        errorHandler.setRetryListeners(new RetryListener() {
            @Override
            public void failedDelivery(ConsumerRecord<?, ?> record, Exception ex, int deliveryAttempt) {
                if (record.value() instanceof PaymentKafkaEvent event) {
                    log.warn("Kafka retry attempt={} failed for eventId={} reason={}",
                            deliveryAttempt, event.eventId(), ex.getMessage());
                    eventLogRepository.findByEventId(event.eventId()).ifPresent(entry -> {
                        entry.setRetryCount(deliveryAttempt);
                        entry.setStatus(KafkaEventStatus.RETRYING);
                        entry.setLastError(ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage());
                        entry.setUpdatedAt(Instant.now());
                        eventLogRepository.save(entry);
                    });
                }
            }
        });

        return errorHandler;
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<Object, Object> kafkaListenerContainerFactory(
            ConsumerFactory<Object, Object> consumerFactory,
            DefaultErrorHandler kafkaErrorHandler) {
        ConcurrentKafkaListenerContainerFactory<Object, Object> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(kafkaErrorHandler);
        return factory;
    }
}
