package com.payflow.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.domain.entity.LedgerAccount;
import com.payflow.domain.entity.LedgerEntry;
import com.payflow.domain.entity.LedgerJournal;
import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.AccountType;
import com.payflow.domain.enums.EntryType;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.dto.LedgerDtos.*;
import com.payflow.exception.LedgerInvariantException;
import com.payflow.repository.LedgerAccountRepository;
import com.payflow.repository.LedgerEntryRepository;
import com.payflow.repository.LedgerJournalRepository;
import com.payflow.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class LedgerService {

    private static final Logger log = LoggerFactory.getLogger(LedgerService.class);
    private static final String BALANCE_CACHE_PREFIX = "payflow:balance:";

    private final LedgerAccountRepository accountRepository;
    private final LedgerJournalRepository journalRepository;
    private final LedgerEntryRepository entryRepository;
    private final PaymentRepository paymentRepository;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Duration balanceCacheTtl;

    public LedgerService(
            LedgerAccountRepository accountRepository,
            LedgerJournalRepository journalRepository,
            LedgerEntryRepository entryRepository,
            PaymentRepository paymentRepository,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${payflow.balance-cache.ttl-seconds:120}") long balanceCacheTtlSeconds) {
        this.accountRepository = accountRepository;
        this.journalRepository = journalRepository;
        this.entryRepository = entryRepository;
        this.paymentRepository = paymentRepository;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.balanceCacheTtl = Duration.ofSeconds(balanceCacheTtlSeconds);
    }

    @Transactional
    public void postCaptureJournal(Payment payment) {
        if (journalRepository.findByPaymentIdAndEventType(payment.getId(), "CAPTURE").isPresent()) {
            log.debug("Capture journal already exists for payment {}", payment.getPublicId());
            return;
        }
        LedgerAccount clearingAccount = getOrCreateAccount(
                "CUSTOMER_CLEARING:" + payment.getCurrency(), null, AccountType.CLEARING, payment.getCurrency());
        LedgerAccount merchantAccount = getOrCreateAccount(
                merchantAccountCode(payment.getMerchantId(), payment.getCurrency()),
                payment.getMerchantId(), AccountType.LIABILITY, payment.getCurrency());

        Instant now = Instant.now();
        LedgerJournal journal = new LedgerJournal(
                UUID.randomUUID(),
                payment.getId(),
                "CAPTURE",
                "Capture settlement for " + payment.getPublicId(),
                now
        );
        journalRepository.save(journal);

        List<LedgerEntry> entries = List.of(
                new LedgerEntry(UUID.randomUUID(), journal.getId(), clearingAccount.getId(),
                        payment.getId(), EntryType.DEBIT, payment.getAmountCents(), payment.getCurrency(), now),
                new LedgerEntry(UUID.randomUUID(), journal.getId(), merchantAccount.getId(),
                        payment.getId(), EntryType.CREDIT, payment.getAmountCents(), payment.getCurrency(), now)
        );
        assertJournalBalanced(entries);
        entryRepository.saveAll(entries);
        evictMerchantBalanceCache(payment.getMerchantId(), payment.getCurrency());
        log.info("Posted double-entry CAPTURE journal for payment={} amount={} {}",
                payment.getPublicId(), payment.getAmountCents(), payment.getCurrency());
    }

    @Transactional
    public void postRefundJournal(Payment payment) {
        if (journalRepository.findByPaymentIdAndEventType(payment.getId(), "REFUND").isPresent()) {
            log.debug("Refund journal already exists for payment {}", payment.getPublicId());
            return;
        }
        LedgerAccount clearingAccount = getOrCreateAccount(
                "CUSTOMER_CLEARING:" + payment.getCurrency(), null, AccountType.CLEARING, payment.getCurrency());
        LedgerAccount merchantAccount = getOrCreateAccount(
                merchantAccountCode(payment.getMerchantId(), payment.getCurrency()),
                payment.getMerchantId(), AccountType.LIABILITY, payment.getCurrency());

        Instant now = Instant.now();
        LedgerJournal journal = new LedgerJournal(
                UUID.randomUUID(),
                payment.getId(),
                "REFUND",
                "Refund reversal for " + payment.getPublicId(),
                now
        );
        journalRepository.save(journal);

        List<LedgerEntry> entries = List.of(
                new LedgerEntry(UUID.randomUUID(), journal.getId(), merchantAccount.getId(),
                        payment.getId(), EntryType.DEBIT, payment.getAmountCents(), payment.getCurrency(), now),
                new LedgerEntry(UUID.randomUUID(), journal.getId(), clearingAccount.getId(),
                        payment.getId(), EntryType.CREDIT, payment.getAmountCents(), payment.getCurrency(), now)
        );
        assertJournalBalanced(entries);
        entryRepository.saveAll(entries);
        evictMerchantBalanceCache(payment.getMerchantId(), payment.getCurrency());
        log.info("Posted double-entry REFUND journal for payment={} amount={} {}",
                payment.getPublicId(), payment.getAmountCents(), payment.getCurrency());
    }

    public MerchantBalanceResponse getMerchantBalance(String merchantId, String currency) {
        long startNanos = System.nanoTime();
        String normalizedCurrency = currency.toUpperCase(Locale.ROOT);
        String cacheKey = balanceCacheKey(merchantId, normalizedCurrency);

        String cachedJson = redisTemplate.opsForValue().get(cacheKey);
        if (cachedJson != null) {
            try {
                CachedBalance cached = objectMapper.readValue(cachedJson, CachedBalance.class);
                long latencyMs = Math.max(1, (System.nanoTime() - startNanos) / 1_000_000);
                return new MerchantBalanceResponse(
                        cached.merchantId(),
                        cached.currency(),
                        cached.availableBalanceCents(),
                        cached.pendingAuthorizationCents(),
                        cached.totalCapturedCents(),
                        cached.totalRefundedCents(),
                        true,
                        latencyMs,
                        cached.computedAt()
                );
            } catch (JsonProcessingException ignored) {
                // Fall through and recompute from ledger
            }
        }

        long availableBalance = 0L;
        if (merchantId != null) {
            Optional<LedgerAccount> merchantAccount = accountRepository.findByCode(
                    merchantAccountCode(merchantId, normalizedCurrency));
            if (merchantAccount.isPresent()) {
                availableBalance = entryRepository.calculateNetBalanceForAccount(merchantAccount.get().getId());
            }
        } else {
            // Platform-wide net liability across all merchant accounts
            availableBalance = accountRepository.findAll().stream()
                    .filter(a -> a.getAccountType() == AccountType.LIABILITY && normalizedCurrency.equals(a.getCurrency()))
                    .mapToLong(a -> entryRepository.calculateNetBalanceForAccount(a.getId()))
                    .sum();
        }

        long pendingAuthorization = paymentRepository.sumAmountByMerchantAndStatuses(
                merchantId, List.of(PaymentStatus.AUTHORIZED));
        long capturedOnly = paymentRepository.sumAmountByMerchantAndStatuses(
                merchantId, List.of(PaymentStatus.CAPTURED));
        long refunded = paymentRepository.sumAmountByMerchantAndStatuses(
                merchantId, List.of(PaymentStatus.REFUNDED));
        long totalCaptured = capturedOnly + refunded;

        Instant now = Instant.now();
        CachedBalance toCache = new CachedBalance(
                merchantId != null ? merchantId : "ALL_MERCHANTS",
                normalizedCurrency,
                availableBalance,
                pendingAuthorization,
                totalCaptured,
                refunded,
                now
        );
        try {
            redisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(toCache), balanceCacheTtl);
        } catch (JsonProcessingException ignored) {
        }

        long latencyMs = Math.max(1, (System.nanoTime() - startNanos) / 1_000_000);
        return new MerchantBalanceResponse(
                toCache.merchantId(),
                toCache.currency(),
                availableBalance,
                pendingAuthorization,
                totalCaptured,
                refunded,
                false,
                latencyMs,
                now
        );
    }

    public void evictMerchantBalanceCache(String merchantId, String currency) {
        String normalizedCurrency = currency.toUpperCase(Locale.ROOT);
        if (merchantId != null) {
            redisTemplate.delete(balanceCacheKey(merchantId, normalizedCurrency));
        }
        redisTemplate.delete(balanceCacheKey(null, normalizedCurrency));
    }

    public LedgerOverviewResponse getLedgerOverview(String merchantScope) {
        List<LedgerAccount> accounts = accountRepository.findAll().stream()
                .filter(a -> merchantScope == null || merchantScope.equals(a.getMerchantId()))
                .toList();

        Map<UUID, String> accountCodeById = accountRepository.findAll().stream()
                .collect(Collectors.toMap(LedgerAccount::getId, LedgerAccount::getCode));

        List<LedgerAccountSummary> accountSummaries = accounts.stream()
                .map(a -> new LedgerAccountSummary(
                        a.getId(),
                        a.getCode(),
                        a.getMerchantId(),
                        a.getAccountType(),
                        a.getCurrency(),
                        entryRepository.calculateNetBalanceForAccount(a.getId())
                ))
                .toList();

        List<LedgerJournal> journals = journalRepository.findAllByOrderByCreatedAtDesc();
        List<LedgerJournalDto> journalDtos = new ArrayList<>();
        for (LedgerJournal j : journals) {
            List<LedgerEntry> entries = entryRepository.findByJournalId(j.getId());
            if (merchantScope != null) {
                boolean belongsToMerchant = entries.stream()
                        .map(e -> accountCodeById.getOrDefault(e.getAccountId(), ""))
                        .anyMatch(code -> code.contains(":" + merchantScope + ":"));
                if (!belongsToMerchant) {
                    continue;
                }
            }
            List<LedgerEntryDto> entryDtos = entries.stream()
                    .map(e -> toEntryDto(e, accountCodeById.getOrDefault(e.getAccountId(), "UNKNOWN")))
                    .toList();
            journalDtos.add(new LedgerJournalDto(
                    j.getId(), j.getPaymentId(), j.getEventType(), j.getDescription(), j.getCreatedAt(), entryDtos));
            if (journalDtos.size() >= 50) {
                break;
            }
        }

        long totalDebits = entryRepository.sumAllByEntryType(EntryType.DEBIT);
        long totalCredits = entryRepository.sumAllByEntryType(EntryType.CREDIT);

        return new LedgerOverviewResponse(
                totalDebits,
                totalCredits,
                totalDebits == totalCredits,
                accountSummaries,
                journalDtos
        );
    }

    public List<LedgerEntryDto> getEntriesForPayment(UUID paymentId) {
        Map<UUID, String> accountCodeById = accountRepository.findAll().stream()
                .collect(Collectors.toMap(LedgerAccount::getId, LedgerAccount::getCode));
        return entryRepository.findByPaymentIdOrderByCreatedAtAsc(paymentId).stream()
                .map(e -> toEntryDto(e, accountCodeById.getOrDefault(e.getAccountId(), "UNKNOWN")))
                .toList();
    }

    private LedgerEntryDto toEntryDto(LedgerEntry entry, String accountCode) {
        return new LedgerEntryDto(
                entry.getId(),
                entry.getJournalId(),
                entry.getPaymentId(),
                accountCode,
                entry.getEntryType(),
                entry.getAmountCents(),
                entry.getCurrency(),
                entry.getCreatedAt()
        );
    }

    public void assertJournalBalanced(List<LedgerEntry> entries) {
        long debits = entries.stream()
                .filter(e -> e.getEntryType() == EntryType.DEBIT)
                .mapToLong(LedgerEntry::getAmountCents)
                .sum();
        long credits = entries.stream()
                .filter(e -> e.getEntryType() == EntryType.CREDIT)
                .mapToLong(LedgerEntry::getAmountCents)
                .sum();
        if (debits != credits || debits <= 0) {
            throw new LedgerInvariantException(
                    String.format("Double-entry invariant violated: debits (%d) != credits (%d)", debits, credits));
        }
    }

    private LedgerAccount getOrCreateAccount(String code, String merchantId, AccountType type, String currency) {
        return accountRepository.findByCode(code)
                .orElseGet(() -> accountRepository.save(
                        new LedgerAccount(UUID.randomUUID(), code, merchantId, type, currency, Instant.now())
                ));
    }

    public static String merchantAccountCode(String merchantId, String currency) {
        return "MERCHANT_AVAILABLE:" + merchantId + ":" + currency.toUpperCase(Locale.ROOT);
    }

    private String balanceCacheKey(String merchantId, String currency) {
        return BALANCE_CACHE_PREFIX + (merchantId != null ? merchantId : "ALL") + ":" + currency;
    }

    public record CachedBalance(
            String merchantId,
            String currency,
            Long availableBalanceCents,
            Long pendingAuthorizationCents,
            Long totalCapturedCents,
            Long totalRefundedCents,
            Instant computedAt
    ) {}
}
