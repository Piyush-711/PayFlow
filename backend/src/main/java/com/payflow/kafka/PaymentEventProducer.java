package com.payflow.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.domain.entity.KafkaEventLog;
import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.repository.KafkaEventLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class PaymentEventProducer {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventProducer.class);

    private final KafkaTemplate<Object, Object> kafkaTemplate;
    private final KafkaEventLogRepository eventLogRepository;
    private final ObjectMapper objectMapper;
    private final String paymentEventsTopic;
    private final AtomicBoolean simulateFailure = new AtomicBoolean(false);

    public PaymentEventProducer(
            KafkaTemplate<Object, Object> kafkaTemplate,
            KafkaEventLogRepository eventLogRepository,
            ObjectMapper objectMapper,
            @Value("${payflow.kafka.topics.payment-events:payflow.payment.events}") String paymentEventsTopic) {
        this.kafkaTemplate = kafkaTemplate;
        this.eventLogRepository = eventLogRepository;
        this.objectMapper = objectMapper;
        this.paymentEventsTopic = paymentEventsTopic;
    }

    public boolean isSimulateFailureEnabled() {
        return simulateFailure.get();
    }

    public void setSimulateFailure(boolean enabled) {
        simulateFailure.set(enabled);
    }

    public void publish(PaymentKafkaEvent rawEvent) {
        PaymentKafkaEvent event = new PaymentKafkaEvent(
                rawEvent.eventId(),
                rawEvent.paymentId(),
                rawEvent.publicId(),
                rawEvent.merchantId(),
                rawEvent.eventType(),
                rawEvent.amountCents(),
                rawEvent.currency(),
                rawEvent.status(),
                rawEvent.occurredAt(),
                rawEvent.simulateFailure() || simulateFailure.get()
        );

        String payloadJson = serialize(event);
        Instant now = Instant.now();
        KafkaEventLog logEntry = eventLogRepository.findByEventId(event.eventId())
                .orElseGet(() -> new KafkaEventLog(
                        UUID.randomUUID(),
                        event.eventId(),
                        event.paymentId(),
                        event.eventType().name(),
                        paymentEventsTopic,
                        payloadJson,
                        KafkaEventStatus.PUBLISHED,
                        0,
                        null,
                        now,
                        now
                ));
        eventLogRepository.save(logEntry);

        try {
            kafkaTemplate.send(paymentEventsTopic, event.paymentId().toString(), event)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to send Kafka event {} to topic {}: {}",
                                    event.eventId(), paymentEventsTopic, ex.getMessage());
                        } else {
                            log.debug("Published Kafka event {} type={} offset={}",
                                    event.eventId(), event.eventType(),
                                    result != null ? result.getRecordMetadata().offset() : -1);
                        }
                    });
        } catch (Exception ex) {
            log.error("Kafka dispatch error for event {}: {}", event.eventId(), ex.getMessage());
        }
    }

    private String serialize(PaymentKafkaEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }
}
