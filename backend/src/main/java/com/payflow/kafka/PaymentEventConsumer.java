package com.payflow.kafka;

import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.domain.enums.PaymentEventType;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.repository.KafkaEventLogRepository;
import com.payflow.repository.PaymentRepository;
import com.payflow.service.LedgerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class PaymentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventConsumer.class);

    private final PaymentRepository paymentRepository;
    private final LedgerService ledgerService;
    private final KafkaEventLogRepository eventLogRepository;
    private final PaymentEventProducer producer;
    private final String dlqTopic;

    public PaymentEventConsumer(
            PaymentRepository paymentRepository,
            LedgerService ledgerService,
            KafkaEventLogRepository eventLogRepository,
            PaymentEventProducer producer,
            @Value("${payflow.kafka.topics.payment-events-dlq:payflow.payment.events.dlq}") String dlqTopic) {
        this.paymentRepository = paymentRepository;
        this.ledgerService = ledgerService;
        this.eventLogRepository = eventLogRepository;
        this.producer = producer;
        this.dlqTopic = dlqTopic;
    }

    @KafkaListener(
            topics = "${payflow.kafka.topics.payment-events:payflow.payment.events}",
            groupId = "${spring.kafka.consumer.group-id:payflow-ledger-consumer}",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void onPaymentEvent(PaymentKafkaEvent event) {
        log.info("Consuming payment event eventId={} type={} payment={}",
                event.eventId(), event.eventType(), event.publicId());

        if (event.simulateFailure() || producer.isSimulateFailureEnabled()) {
            throw new IllegalStateException("Simulated downstream ledger/webhook failure for event " + event.eventId());
        }

        if (event.eventType() == PaymentEventType.PAYMENT_CAPTURED) {
            Payment payment = paymentRepository.findById(event.paymentId())
                    .orElseThrow(() -> new IllegalStateException("Payment not found for ledger posting: " + event.paymentId()));
            ledgerService.postCaptureJournal(payment);
        } else if (event.eventType() == PaymentEventType.PAYMENT_REFUNDED) {
            Payment payment = paymentRepository.findById(event.paymentId())
                    .orElseThrow(() -> new IllegalStateException("Payment not found for refund posting: " + event.paymentId()));
            ledgerService.postRefundJournal(payment);
        }

        eventLogRepository.findByEventId(event.eventId()).ifPresent(entry -> {
            entry.setStatus(KafkaEventStatus.PROCESSED);
            entry.setLastError(null);
            entry.setUpdatedAt(Instant.now());
            eventLogRepository.save(entry);
        });
    }

    @KafkaListener(
            topics = "${payflow.kafka.topics.payment-events-dlq:payflow.payment.events.dlq}",
            groupId = "payflow-dlq-monitor"
    )
    public void onDeadLetterEvent(PaymentKafkaEvent event) {
        log.error("Event routed to DLQ eventId={} type={} payment={}",
                event.eventId(), event.eventType(), event.publicId());
        eventLogRepository.findByEventId(event.eventId()).ifPresent(entry -> {
            entry.setStatus(KafkaEventStatus.DLQ);
            entry.setTopic(dlqTopic);
            entry.setUpdatedAt(Instant.now());
            eventLogRepository.save(entry);
        });
    }
}
