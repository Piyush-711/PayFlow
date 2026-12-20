package com.payflow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.domain.entity.KafkaEventLog;
import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.dto.EventDtos.EventPipelineStatusResponse;
import com.payflow.dto.EventDtos.KafkaEventLogDto;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.exception.ResourceNotFoundException;
import com.payflow.kafka.PaymentEventProducer;
import com.payflow.repository.KafkaEventLogRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class EventPipelineService {

    private final KafkaEventLogRepository eventLogRepository;
    private final PaymentEventProducer producer;
    private final ObjectMapper objectMapper;
    private final String paymentEventsTopic;

    public EventPipelineService(
            KafkaEventLogRepository eventLogRepository,
            PaymentEventProducer producer,
            ObjectMapper objectMapper,
            @Value("${payflow.kafka.topics.payment-events:payflow.payment.events}") String paymentEventsTopic) {
        this.eventLogRepository = eventLogRepository;
        this.producer = producer;
        this.objectMapper = objectMapper;
        this.paymentEventsTopic = paymentEventsTopic;
    }

    public EventPipelineStatusResponse getPipelineStatus() {
        List<KafkaEventLog> all = eventLogRepository.findAllByOrderByCreatedAtDesc();
        long processed = all.stream().filter(e -> e.getStatus() == KafkaEventStatus.PROCESSED || e.getStatus() == KafkaEventStatus.REPLAYED).count();
        long retrying = all.stream().filter(e -> e.getStatus() == KafkaEventStatus.RETRYING).count();
        long dlq = all.stream().filter(e -> e.getStatus() == KafkaEventStatus.DLQ).count();

        List<KafkaEventLogDto> dtos = all.stream()
                .limit(100)
                .map(e -> new KafkaEventLogDto(
                        e.getId(),
                        e.getEventId(),
                        e.getPaymentId(),
                        e.getEventType(),
                        e.getTopic(),
                        e.getPayload(),
                        e.getStatus(),
                        e.getRetryCount(),
                        e.getLastError(),
                        e.getCreatedAt(),
                        e.getUpdatedAt()
                ))
                .toList();

        return new EventPipelineStatusResponse(
                all.size(),
                processed,
                retrying,
                dlq,
                producer.isSimulateFailureEnabled(),
                dtos
        );
    }

    public boolean toggleFailureSimulation(boolean enabled) {
        producer.setSimulateFailure(enabled);
        return producer.isSimulateFailureEnabled();
    }

    @Transactional
    public KafkaEventLogDto replayDlqEvent(UUID logId) {
        KafkaEventLog existing = eventLogRepository.findById(logId)
                .orElseThrow(() -> new ResourceNotFoundException("Kafka event log not found: " + logId));
        try {
            PaymentKafkaEvent original = objectMapper.readValue(existing.getPayload(), PaymentKafkaEvent.class);
            // Disable failure flag on replay so recovery succeeds when simulation is off
            PaymentKafkaEvent replayEvent = new PaymentKafkaEvent(
                    "evt_replay_" + UUID.randomUUID().toString().substring(0, 12),
                    original.paymentId(),
                    original.publicId(),
                    original.merchantId(),
                    original.eventType(),
                    original.amountCents(),
                    original.currency(),
                    original.status(),
                    Instant.now(),
                    false
            );
            existing.setStatus(KafkaEventStatus.REPLAYED);
            existing.setTopic(paymentEventsTopic);
            existing.setUpdatedAt(Instant.now());
            eventLogRepository.save(existing);

            producer.publish(replayEvent);

            return new KafkaEventLogDto(
                    existing.getId(),
                    existing.getEventId(),
                    existing.getPaymentId(),
                    existing.getEventType(),
                    existing.getTopic(),
                    existing.getPayload(),
                    existing.getStatus(),
                    existing.getRetryCount(),
                    existing.getLastError(),
                    existing.getCreatedAt(),
                    existing.getUpdatedAt()
            );
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to replay DLQ event: " + ex.getMessage(), ex);
        }
    }
}
