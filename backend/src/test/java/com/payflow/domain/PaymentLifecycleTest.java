package com.payflow.domain;

import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.exception.InvalidPaymentStateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentLifecycleTest {

    @Test
    void fullHappyPathLifecycleTransitionsSucceed() {
        Payment payment = newPayment(PaymentStatus.CREATED);
        Instant t1 = Instant.now();
        Instant t2 = t1.plusSeconds(10);
        Instant t3 = t1.plusSeconds(20);

        payment.transitionTo(PaymentStatus.AUTHORIZED, t1);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
        assertThat(payment.getAuthorizedAt()).isEqualTo(t1);

        payment.transitionTo(PaymentStatus.CAPTURED, t2);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(payment.getCapturedAt()).isEqualTo(t2);

        payment.transitionTo(PaymentStatus.REFUNDED, t3);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getRefundedAt()).isEqualTo(t3);
        assertThat(payment.getStatus().allowedNextStates()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "CREATED, CAPTURED",
            "CREATED, REFUNDED",
            "CREATED, CREATED",
            "AUTHORIZED, CREATED",
            "AUTHORIZED, AUTHORIZED",
            "AUTHORIZED, REFUNDED",
            "CAPTURED, CREATED",
            "CAPTURED, AUTHORIZED",
            "CAPTURED, CAPTURED",
            "REFUNDED, CREATED",
            "REFUNDED, AUTHORIZED",
            "REFUNDED, CAPTURED",
            "REFUNDED, REFUNDED"
    })
    void invalidStateTransitionsAreRejected(PaymentStatus current, PaymentStatus target) {
        Payment payment = newPayment(current);

        assertThatThrownBy(() -> payment.transitionTo(target, Instant.now()))
                .isInstanceOf(InvalidPaymentStateException.class)
                .hasMessageContaining("Invalid state transition from " + current + " to " + target);
        assertThat(payment.getStatus()).isEqualTo(current);
    }

    private Payment newPayment(PaymentStatus status) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setPublicId("pay_test_123456");
        p.setMerchantId("merch_acme_01");
        p.setAmountCents(5000L);
        p.setCurrency("USD");
        p.setStatus(status);
        p.setCreatedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        return p;
    }
}
