package com.payflow.config;

import com.payflow.domain.entity.KafkaEventLog;
import com.payflow.domain.entity.Payment;
import com.payflow.domain.entity.PaymentStateTransition;
import com.payflow.domain.entity.User;
import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.domain.enums.Role;
import com.payflow.repository.KafkaEventLogRepository;
import com.payflow.repository.PaymentRepository;
import com.payflow.repository.PaymentStateTransitionRepository;
import com.payflow.repository.UserRepository;
import com.payflow.service.LedgerService;
import com.payflow.service.ReconciliationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Component
@Profile("!test")
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentStateTransitionRepository transitionRepository;
    private final KafkaEventLogRepository eventLogRepository;
    private final LedgerService ledgerService;
    private final ReconciliationService reconciliationService;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(
            UserRepository userRepository,
            PaymentRepository paymentRepository,
            PaymentStateTransitionRepository transitionRepository,
            KafkaEventLogRepository eventLogRepository,
            LedgerService ledgerService,
            ReconciliationService reconciliationService,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.paymentRepository = paymentRepository;
        this.transitionRepository = transitionRepository;
        this.eventLogRepository = eventLogRepository;
        this.ledgerService = ledgerService;
        this.reconciliationService = reconciliationService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }
        log.info("Seeding initial PayFlow users, payments, ledger journals, and reconciliation baseline...");

        Instant now = Instant.now();

        userRepository.saveAll(List.of(
                new User(UUID.randomUUID(), "admin@payflow.dev", passwordEncoder.encode("Payflow@2026"),
                        "Elena Vance", Role.ADMIN, null, now),
                new User(UUID.randomUUID(), "merchant@acme.io", passwordEncoder.encode("Payflow@2026"),
                        "Marcus Chen (Acme Corp)", Role.MERCHANT, "merch_acme_01", now),
                new User(UUID.randomUUID(), "ops@payflow.dev", passwordEncoder.encode("Payflow@2026"),
                        "Aria Patel", Role.OPERATOR, null, now)
        ));

        seedPayment("pay_9f2a104c81b04e11", "merch_acme_01", "claire.dubois@lumen.co", "Claire Dubois",
                48500L, "USD", PaymentStatus.CAPTURED, "Visa", "4242",
                "Enterprise Annual License", now.minus(3, ChronoUnit.DAYS), true);

        seedPayment("pay_7c41e82b03a149d2", "merch_acme_01", "david.kim@novalabs.ai", "David Kim",
                129900L, "USD", PaymentStatus.CAPTURED, "Mastercard", "5555",
                "Cloud Compute Usage — Dec", now.minus(2, ChronoUnit.DAYS), true);

        seedPayment("pay_3e88b29d47c24a05", "merch_acme_01", "sofia.rossi@atelier.it", "Sofia Rossi",
                24000L, "USD", PaymentStatus.REFUNDED, "Amex", "0005",
                "Design Systems Seat Add-on", now.minus(36, ChronoUnit.HOURS), true);

        seedPayment("pay_6a19d55f91e840c3", "merch_acme_01", "liam.oconnor@verge.io", "Liam O'Connor",
                89000L, "USD", PaymentStatus.AUTHORIZED, "Visa", "1881",
                "Pre-authorized Hardware Deposit", now.minus(8, ChronoUnit.HOURS), false);

        seedPayment("pay_2d74c11a60f34e99", "merch_acme_01", "hana.takahashi@kuro.jp", "Hana Takahashi",
                15500L, "USD", PaymentStatus.CREATED, "Mastercard", "4444",
                "API Tier Upgrade Checkout", now.minus(2, ChronoUnit.HOURS), false);

        seedPayment("pay_8b50f33c22d941ab", "merch_acme_01", "noah.miller@orbit.dev", "Noah Miller",
                320000L, "USD", PaymentStatus.CAPTURED, "Visa", "4242",
                "Dedicated Cluster Reservation", now.minus(45, ChronoUnit.MINUTES), true);

        reconciliationService.runReconciliation("STARTUP_SEED");
        log.info("PayFlow seed complete.");
    }

    private void seedPayment(String publicId, String merchantId, String email, String name,
                             long amountCents, String currency, PaymentStatus finalStatus,
                             String brand, String last4, String description, Instant createdAt,
                             boolean postLedger) {
        UUID id = UUID.randomUUID();
        Payment p = new Payment();
        p.setId(id);
        p.setPublicId(publicId);
        p.setMerchantId(merchantId);
        p.setCustomerEmail(email);
        p.setCustomerName(name);
        p.setAmountCents(amountCents);
        p.setCurrency(currency);
        p.setStatus(PaymentStatus.CREATED);
        p.setPaymentMethodBrand(brand);
        p.setPaymentMethodLast4(last4);
        p.setDescription(description);
        p.setIdempotencyKey("seed_" + publicId);
        p.setCreatedAt(createdAt);
        p.setUpdatedAt(createdAt);

        p = paymentRepository.save(p);
        transitionRepository.save(new PaymentStateTransition(
                UUID.randomUUID(), id, null, PaymentStatus.CREATED,
                "system@payflow.dev", "Payment intent created", createdAt));
        recordSeedEvent(id, "PAYMENT_CREATED", createdAt);

        if (finalStatus == PaymentStatus.AUTHORIZED || finalStatus == PaymentStatus.CAPTURED || finalStatus == PaymentStatus.REFUNDED) {
            Instant authAt = createdAt.plus(2, ChronoUnit.MINUTES);
            p.transitionTo(PaymentStatus.AUTHORIZED, authAt);
            p = paymentRepository.save(p);
            transitionRepository.save(new PaymentStateTransition(
                    UUID.randomUUID(), id, PaymentStatus.CREATED, PaymentStatus.AUTHORIZED,
                    "system@payflow.dev", "Card authorization approved", authAt));
            recordSeedEvent(id, "PAYMENT_AUTHORIZED", authAt);
        }

        if (finalStatus == PaymentStatus.CAPTURED || finalStatus == PaymentStatus.REFUNDED) {
            Instant capAt = createdAt.plus(5, ChronoUnit.MINUTES);
            p.transitionTo(PaymentStatus.CAPTURED, capAt);
            p = paymentRepository.save(p);
            transitionRepository.save(new PaymentStateTransition(
                    UUID.randomUUID(), id, PaymentStatus.AUTHORIZED, PaymentStatus.CAPTURED,
                    "system@payflow.dev", "Funds captured", capAt));
            recordSeedEvent(id, "PAYMENT_CAPTURED", capAt);
            if (postLedger) {
                ledgerService.postCaptureJournal(p);
            }
        }

        if (finalStatus == PaymentStatus.REFUNDED) {
            Instant refAt = createdAt.plus(4, ChronoUnit.HOURS);
            p.transitionTo(PaymentStatus.REFUNDED, refAt);
            p = paymentRepository.save(p);
            transitionRepository.save(new PaymentStateTransition(
                    UUID.randomUUID(), id, PaymentStatus.CAPTURED, PaymentStatus.REFUNDED,
                    "merchant@acme.io", "Customer requested refund", refAt));
            recordSeedEvent(id, "PAYMENT_REFUNDED", refAt);
            if (postLedger) {
                ledgerService.postRefundJournal(p);
            }
        }
    }

    private void recordSeedEvent(UUID paymentId, String eventType, Instant at) {
        String eventId = "evt_seed_" + UUID.randomUUID().toString().substring(0, 12);
        eventLogRepository.save(new KafkaEventLog(
                UUID.randomUUID(),
                eventId,
                paymentId,
                eventType,
                "payflow.payment.events",
                "{\"eventId\":\"" + eventId + "\",\"paymentId\":\"" + paymentId + "\",\"eventType\":\"" + eventType + "\"}",
                KafkaEventStatus.PROCESSED,
                0,
                null,
                at,
                at
        ));
    }
}
