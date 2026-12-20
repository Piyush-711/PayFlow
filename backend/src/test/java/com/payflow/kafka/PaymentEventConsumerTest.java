package com.payflow.kafka;

import com.payflow.domain.entity.KafkaEventLog;
import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.domain.enums.PaymentEventType;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.repository.KafkaEventLogRepository;
import com.payflow.repository.PaymentRepository;
import com.payflow.service.LedgerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentEventConsumerTest {

    @Mock private PaymentRepository paymentRepository;
    @Mock private LedgerService ledgerService;
    @Mock private KafkaEventLogRepository eventLogRepository;
    @Mock private PaymentEventProducer producer;

    private PaymentEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new PaymentEventConsumer(
                paymentRepository, ledgerService, eventLogRepository, producer, "payflow.payment.events.dlq");
    }

    @Test
    void processesCaptureEventAndUpdatesLogStatus() {
        UUID paymentId = UUID.randomUUID();
        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setPublicId("pay_cap_1");
        payment.setStatus(PaymentStatus.CAPTURED);
        payment.setAmountCents(5000L);
        payment.setCurrency("USD");

        KafkaEventLog logEntry = new KafkaEventLog(
                UUID.randomUUID(), "evt_1", paymentId, "PAYMENT_CAPTURED",
                "payflow.payment.events", "{}", KafkaEventStatus.PUBLISHED, 0, null, Instant.now(), Instant.now());

        when(producer.isSimulateFailureEnabled()).thenReturn(false);
        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));
        when(eventLogRepository.findByEventId("evt_1")).thenReturn(Optional.of(logEntry));

        consumer.onPaymentEvent(new PaymentKafkaEvent(
                "evt_1", paymentId, "pay_cap_1", "merch_acme_01",
                PaymentEventType.PAYMENT_CAPTURED, 5000L, "USD", "CAPTURED", Instant.now(), false));

        verify(ledgerService).postCaptureJournal(payment);
        assertThat(logEntry.getStatus()).isEqualTo(KafkaEventStatus.PROCESSED);
    }

    @Test
    void throwsOnSimulatedFailureSoErrorHandlerRetriesAndRoutesToDlq() {
        UUID paymentId = UUID.randomUUID();
        when(producer.isSimulateFailureEnabled()).thenReturn(true);

        assertThatThrownBy(() -> consumer.onPaymentEvent(new PaymentKafkaEvent(
                "evt_fail", paymentId, "pay_fail", "merch_acme_01",
                PaymentEventType.PAYMENT_CAPTURED, 5000L, "USD", "CAPTURED", Instant.now(), false)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Simulated downstream ledger/webhook failure");

        verifyNoInteractions(ledgerService);
    }

    @Test
    void deadLetterConsumerMarksEventStatusAsDlq() {
        UUID paymentId = UUID.randomUUID();
        KafkaEventLog logEntry = new KafkaEventLog(
                UUID.randomUUID(), "evt_dlq", paymentId, "PAYMENT_CAPTURED",
                "payflow.payment.events", "{}", KafkaEventStatus.RETRYING, 2, "Timeout", Instant.now(), Instant.now());

        when(eventLogRepository.findByEventId("evt_dlq")).thenReturn(Optional.of(logEntry));

        consumer.onDeadLetterEvent(new PaymentKafkaEvent(
                "evt_dlq", paymentId, "pay_dlq", "merch_acme_01",
                PaymentEventType.PAYMENT_CAPTURED, 5000L, "USD", "CAPTURED", Instant.now(), true));

        assertThat(logEntry.getStatus()).isEqualTo(KafkaEventStatus.DLQ);
        assertThat(logEntry.getTopic()).isEqualTo("payflow.payment.events.dlq");
        verify(eventLogRepository).save(logEntry);
    }
}
