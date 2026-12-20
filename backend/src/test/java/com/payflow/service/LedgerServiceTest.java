package com.payflow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.payflow.domain.entity.LedgerAccount;
import com.payflow.domain.entity.LedgerEntry;
import com.payflow.domain.entity.LedgerJournal;
import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.AccountType;
import com.payflow.domain.enums.EntryType;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.exception.LedgerInvariantException;
import com.payflow.repository.LedgerAccountRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.LedgerJournalRepository;
import com.payflow.repository.PaymentRepository;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock private LedgerAccountRepository accountRepository;
    @Mock private LedgerJournalRepository journalRepository;
    @Mock private LedgerEntryRepository entryRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;

    private ObjectMapper objectMapper;
    private LedgerService ledgerService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        ledgerService = new LedgerService(
                accountRepository, journalRepository, entryRepository,
                paymentRepository, redisTemplate, objectMapper, 120);
    }

    @Test
    void postCaptureJournalCreatesBalancedDoubleEntryAndEvictsBalanceCache() {
        Payment payment = samplePayment(PaymentStatus.CAPTURED, 7500L);
        LedgerAccount clearing = new LedgerAccount(UUID.randomUUID(), "CUSTOMER_CLEARING:USD", null, AccountType.CLEARING, "USD", Instant.now());
        LedgerAccount merchant = new LedgerAccount(UUID.randomUUID(), "MERCHANT_AVAILABLE:merch_acme_01:USD", "merch_acme_01", AccountType.LIABILITY, "USD", Instant.now());

        when(journalRepository.findByPaymentIdAndEventType(payment.getId(), "CAPTURE")).thenReturn(Optional.empty());
        when(accountRepository.findByCode("CUSTOMER_CLEARING:USD")).thenReturn(Optional.of(clearing));
        when(accountRepository.findByCode("MERCHANT_AVAILABLE:merch_acme_01:USD")).thenReturn(Optional.of(merchant));

        ledgerService.postCaptureJournal(payment);

        verify(journalRepository).save(any(LedgerJournal.class));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<LedgerEntry>> captor = ArgumentCaptor.forClass(List.class);
        verify(entryRepository).saveAll(captor.capture());

        List<LedgerEntry> saved = captor.getValue();
        assertThat(saved).hasSize(2);
        assertThat(saved).anyMatch(e -> e.getAccountId().equals(clearing.getId()) && e.getEntryType() == EntryType.DEBIT && e.getAmountCents() == 7500L);
        assertThat(saved).anyMatch(e -> e.getAccountId().equals(merchant.getId()) && e.getEntryType() == EntryType.CREDIT && e.getAmountCents() == 7500L);
        verify(redisTemplate).delete("payflow:balance:merch_acme_01:USD");
    }

    @Test
    void postRefundJournalIsIdempotentWhenAlreadyPosted() {
        Payment payment = samplePayment(PaymentStatus.REFUNDED, 4000L);
        when(journalRepository.findByPaymentIdAndEventType(payment.getId(), "REFUND"))
                .thenReturn(Optional.of(new LedgerJournal()));

        ledgerService.postRefundJournal(payment);

        verify(entryRepository, never()).saveAll(anyList());
    }

    @Test
    void getMerchantBalanceUsesRedisCacheHitWhenAvailable() throws Exception {
        LedgerService.CachedBalance cached = new LedgerService.CachedBalance(
                "merch_acme_01", "USD", 150000L, 25000L, 175000L, 25000L, Instant.now());
        when(valueOperations.get("payflow:balance:merch_acme_01:USD"))
                .thenReturn(objectMapper.writeValueAsString(cached));

        var response = ledgerService.getMerchantBalance("merch_acme_01", "usd");

        assertThat(response.cacheHit()).isTrue();
        assertThat(response.availableBalanceCents()).isEqualTo(150000L);
        verifyNoInteractions(entryRepository);
    }

    @Test
    void getMerchantBalanceComputesFromLedgerAndCachesOnMiss() {
        LedgerAccount merchant = new LedgerAccount(UUID.randomUUID(), "MERCHANT_AVAILABLE:merch_acme_01:USD", "merch_acme_01", AccountType.LIABILITY, "USD", Instant.now());
        when(valueOperations.get("payflow:balance:merch_acme_01:USD")).thenReturn(null);
        when(accountRepository.findByCode("MERCHANT_AVAILABLE:merch_acme_01:USD")).thenReturn(Optional.of(merchant));
        when(entryRepository.calculateNetBalanceForAccount(merchant.getId())).thenReturn(98000L);
        when(paymentRepository.sumAmountByMerchantAndStatuses("merch_acme_01", List.of(PaymentStatus.AUTHORIZED))).thenReturn(12000L);
        when(paymentRepository.sumAmountByMerchantAndStatuses("merch_acme_01", List.of(PaymentStatus.CAPTURED))).thenReturn(98000L);
        when(paymentRepository.sumAmountByMerchantAndStatuses("merch_acme_01", List.of(PaymentStatus.REFUNDED))).thenReturn(5000L);

        var response = ledgerService.getMerchantBalance("merch_acme_01", "USD");

        assertThat(response.cacheHit()).isFalse();
        assertThat(response.availableBalanceCents()).isEqualTo(98000L);
        assertThat(response.pendingAuthorizationCents()).isEqualTo(12000L);
        assertThat(response.totalCapturedCents()).isEqualTo(103000L);
        verify(valueOperations).set(eq("payflow:balance:merch_acme_01:USD"), anyString(), eq(Duration.ofSeconds(120)));
    }

    @Test
    void unbalancedEntriesThrowLedgerInvariantException() {
        UUID journalId = UUID.randomUUID();
        UUID accId = UUID.randomUUID();
        UUID payId = UUID.randomUUID();
        List<LedgerEntry> unbalanced = List.of(
                new LedgerEntry(UUID.randomUUID(), journalId, accId, payId, EntryType.DEBIT, 1000L, "USD", Instant.now()),
                new LedgerEntry(UUID.randomUUID(), journalId, accId, payId, EntryType.CREDIT, 900L, "USD", Instant.now())
        );

        assertThatThrownBy(() -> ledgerService.assertJournalBalanced(unbalanced))
                .isInstanceOf(LedgerInvariantException.class)
                .hasMessageContaining("Double-entry invariant violated");
    }

    private Payment samplePayment(PaymentStatus status, long amountCents) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setPublicId("pay_sample_1");
        p.setMerchantId("merch_acme_01");
        p.setAmountCents(amountCents);
        p.setCurrency("USD");
        p.setStatus(status);
        return p;
    }
}
