package com.payflow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.domain.enums.Role;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.dto.PaymentDtos.CreatePaymentRequest;
import com.payflow.exception.ForbiddenAccessException;
import com.payflow.exception.InvalidPaymentStateException;
import com.payflow.kafka.PaymentEventProducer;
import com.payflow.repository.PaymentRepository;
import com.payflow.repository.PaymentStateTransitionRepository;
import com.payflow.security.PayflowUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock private PaymentRepository paymentRepository;
    @Mock private PaymentStateTransitionRepository transitionRepository;
    @Mock private PaymentEventProducer eventProducer;
    @Mock private LedgerService ledgerService;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;

    private PaymentService paymentService;
    private PayflowUserDetails merchantActor;
    private PayflowUserDetails otherMerchantActor;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        IdempotencyService idempotencyService = new IdempotencyService(redisTemplate, mapper, 86400, 30);
        paymentService = new PaymentService(
                paymentRepository, transitionRepository, idempotencyService, eventProducer, ledgerService);

        merchantActor = new PayflowUserDetails(
                UUID.randomUUID(), "merchant@acme.io", "hash", "Marcus", Role.MERCHANT, "merch_acme_01");
        otherMerchantActor = new PayflowUserDetails(
                UUID.randomUUID(), "other@beta.io", "hash", "Bob", Role.MERCHANT, "merch_beta_02");
    }

    @Test
    void createPaymentPersistsAndPublishesKafkaEvent() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        when(paymentRepository.findByMerchantIdAndIdempotencyKey("merch_acme_01", "idem-create-1")).thenReturn(Optional.empty());

        CreatePaymentRequest req = new CreatePaymentRequest(
                "buyer@example.com", "Alice", 5000L, "USD", "Visa", "4242", "Pro plan", null);

        var res = paymentService.createPayment(req, "idem-create-1", merchantActor);

        assertThat(res.replayed()).isFalse();
        assertThat(res.value().status()).isEqualTo(PaymentStatus.CREATED);
        assertThat(res.value().merchantId()).isEqualTo("merch_acme_01");
        verify(paymentRepository).save(any(Payment.class));
        verify(transitionRepository).save(any());

        ArgumentCaptor<PaymentKafkaEvent> eventCaptor = ArgumentCaptor.forClass(PaymentKafkaEvent.class);
        verify(eventProducer).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue().eventType().name()).isEqualTo("PAYMENT_CREATED");
    }

    @Test
    void merchantCannotTransitionAnotherMerchantsPayment() {
        UUID paymentId = UUID.randomUUID();
        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setPublicId("pay_other");
        payment.setMerchantId("merch_acme_01");
        payment.setStatus(PaymentStatus.CREATED);
        payment.setCurrency("USD");
        payment.setAmountCents(1000L);
        payment.setCreatedAt(Instant.now());
        payment.setUpdatedAt(Instant.now());

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.transitionPayment(
                paymentId, PaymentStatus.AUTHORIZED, "Test", null, otherMerchantActor))
                .isInstanceOf(ForbiddenAccessException.class);
    }

    @Test
    void invalidTransitionThrowsInvalidPaymentStateException() {
        UUID paymentId = UUID.randomUUID();
        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setPublicId("pay_invalid_tx");
        payment.setMerchantId("merch_acme_01");
        payment.setStatus(PaymentStatus.CREATED);
        payment.setCurrency("USD");
        payment.setAmountCents(1000L);
        payment.setCreatedAt(Instant.now());
        payment.setUpdatedAt(Instant.now());

        when(paymentRepository.findById(paymentId)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.transitionPayment(
                paymentId, PaymentStatus.CAPTURED, "Skip auth", null, merchantActor))
                .isInstanceOf(InvalidPaymentStateException.class);
        verifyNoInteractions(eventProducer);
    }
}
