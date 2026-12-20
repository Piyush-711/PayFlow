package com.payflow.service;

import com.payflow.domain.entity.Payment;
import com.payflow.domain.entity.PaymentStateTransition;
import com.payflow.domain.enums.PaymentEventType;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.dto.PaymentDtos.*;
import com.payflow.exception.ForbiddenAccessException;
import com.payflow.exception.ResourceNotFoundException;
import com.payflow.kafka.PaymentEventProducer;
import com.payflow.repository.PaymentRepository;
import com.payflow.repository.PaymentStateTransitionRepository;
import com.payflow.security.PayflowUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final PaymentStateTransitionRepository transitionRepository;
    private final IdempotencyService idempotencyService;
    private final PaymentEventProducer eventProducer;
    private final LedgerService ledgerService;

    public PaymentService(
            PaymentRepository paymentRepository,
            PaymentStateTransitionRepository transitionRepository,
            IdempotencyService idempotencyService,
            PaymentEventProducer eventProducer,
            LedgerService ledgerService) {
        this.paymentRepository = paymentRepository;
        this.transitionRepository = transitionRepository;
        this.idempotencyService = idempotencyService;
        this.eventProducer = eventProducer;
        this.ledgerService = ledgerService;
    }

    public IdempotencyService.IdempotencyResult<PaymentResponse> createPayment(
            CreatePaymentRequest request,
            String idempotencyKey,
            PayflowUserDetails actor) {

        String effectiveMerchantId = resolveMerchantIdForCreate(request.merchantId(), actor);
        String scope = effectiveMerchantId + ":CREATE_PAYMENT";

        IdempotencyService.IdempotencyResult<PaymentResponse> result = idempotencyService.execute(
                scope,
                idempotencyKey,
                request,
                PaymentResponse.class,
                () -> persistNewPayment(request, effectiveMerchantId, idempotencyKey, actor.getEmail())
        );

        if (result.replayed()) {
            PaymentResponse r = result.value();
            return new IdempotencyService.IdempotencyResult<>(withReplayedFlag(r, true), true);
        }
        return result;
    }

    @Transactional
    protected PaymentResponse persistNewPayment(
            CreatePaymentRequest request,
            String merchantId,
            String idempotencyKey,
            String actorEmail) {

        if (StringUtils.hasText(idempotencyKey)) {
            var existing = paymentRepository.findByMerchantIdAndIdempotencyKey(merchantId, idempotencyKey.trim());
            if (existing.isPresent()) {
                return toResponse(existing.get(), true);
            }
        }

        Instant now = Instant.now();
        UUID id = UUID.randomUUID();
        String publicId = "pay_" + id.toString().replace("-", "").substring(0, 16);

        Payment payment = new Payment();
        payment.setId(id);
        payment.setPublicId(publicId);
        payment.setMerchantId(merchantId);
        payment.setCustomerEmail(request.customerEmail().trim().toLowerCase(Locale.ROOT));
        payment.setCustomerName(request.customerName().trim());
        payment.setAmountCents(request.amountCents());
        payment.setCurrency(request.currency().toUpperCase(Locale.ROOT));
        payment.setStatus(PaymentStatus.CREATED);
        payment.setPaymentMethodBrand(request.paymentMethodBrand().trim());
        payment.setPaymentMethodLast4(request.paymentMethodLast4().trim());
        payment.setDescription(request.description());
        payment.setIdempotencyKey(StringUtils.hasText(idempotencyKey) ? idempotencyKey.trim() : null);
        payment.setCreatedAt(now);
        payment.setUpdatedAt(now);

        paymentRepository.save(payment);
        transitionRepository.save(new PaymentStateTransition(
                UUID.randomUUID(), payment.getId(), null, PaymentStatus.CREATED,
                actorEmail, "Payment intent created", now));

        publishLifecycleEvent(payment, PaymentEventType.PAYMENT_CREATED, now);
        return toResponse(payment, false);
    }

    public IdempotencyService.IdempotencyResult<PaymentResponse> transitionPayment(
            UUID paymentId,
            PaymentStatus targetStatus,
            String reason,
            String idempotencyKey,
            PayflowUserDetails actor) {

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        enforceOwnership(payment, actor);

        String scope = payment.getMerchantId() + ":TRANSITION:" + paymentId + ":" + targetStatus.name();
        String effectiveReason = StringUtils.hasText(reason) ? reason.trim() : "Transition to " + targetStatus.name();

        IdempotencyService.IdempotencyResult<PaymentResponse> result = idempotencyService.execute(
                scope,
                idempotencyKey,
                new TransitionPayload(paymentId, targetStatus, effectiveReason),
                PaymentResponse.class,
                () -> executeTransition(paymentId, targetStatus, effectiveReason, actor)
        );

        if (result.replayed()) {
            return new IdempotencyService.IdempotencyResult<>(withReplayedFlag(result.value(), true), true);
        }
        return result;
    }

    @Transactional
    protected PaymentResponse executeTransition(
            UUID paymentId,
            PaymentStatus targetStatus,
            String reason,
            PayflowUserDetails actor) {

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        enforceOwnership(payment, actor);

        PaymentStatus previousStatus = payment.getStatus();
        Instant now = Instant.now();
        payment.transitionTo(targetStatus, now);
        paymentRepository.save(payment);

        transitionRepository.save(new PaymentStateTransition(
                UUID.randomUUID(), payment.getId(), previousStatus, targetStatus,
                actor.getEmail(), reason, now));

        ledgerService.evictMerchantBalanceCache(payment.getMerchantId(), payment.getCurrency());

        PaymentEventType eventType = switch (targetStatus) {
            case AUTHORIZED -> PaymentEventType.PAYMENT_AUTHORIZED;
            case CAPTURED -> PaymentEventType.PAYMENT_CAPTURED;
            case REFUNDED -> PaymentEventType.PAYMENT_REFUNDED;
            case CREATED -> PaymentEventType.PAYMENT_CREATED;
        };
        publishLifecycleEvent(payment, eventType, now);

        return toResponse(payment, false);
    }

    public List<PaymentResponse> listPayments(PayflowUserDetails actor, PaymentStatus statusFilter) {
        List<Payment> payments = actor.isAdminOrOperator()
                ? paymentRepository.findAllByOrderByCreatedAtDesc()
                : paymentRepository.findByMerchantIdOrderByCreatedAtDesc(actor.getMerchantId());

        return payments.stream()
                .filter(p -> statusFilter == null || p.getStatus() == statusFilter)
                .map(p -> toResponse(p, false))
                .toList();
    }

    public PaymentDetailResponse getPaymentDetail(UUID paymentId, PayflowUserDetails actor) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found: " + paymentId));
        enforceOwnership(payment, actor);

        List<PaymentTransitionDto> transitions = transitionRepository.findByPaymentIdOrderByCreatedAtAsc(paymentId)
                .stream()
                .map(t -> new PaymentTransitionDto(
                        t.getId(), t.getFromStatus(), t.getToStatus(), t.getActor(), t.getReason(), t.getCreatedAt()))
                .toList();

        return new PaymentDetailResponse(
                toResponse(payment, false),
                transitions,
                ledgerService.getEntriesForPayment(paymentId)
        );
    }

    public PaymentSummaryMetrics getSummaryMetrics(PayflowUserDetails actor) {
        String merchantScope = actor.isAdminOrOperator() ? null : actor.getMerchantId();
        long created = paymentRepository.countByMerchantAndStatus(merchantScope, PaymentStatus.CREATED);
        long authorized = paymentRepository.countByMerchantAndStatus(merchantScope, PaymentStatus.AUTHORIZED);
        long captured = paymentRepository.countByMerchantAndStatus(merchantScope, PaymentStatus.CAPTURED);
        long refunded = paymentRepository.countByMerchantAndStatus(merchantScope, PaymentStatus.REFUNDED);
        long total = created + authorized + captured + refunded;

        long grossCaptured = paymentRepository.sumAmountByMerchantAndStatuses(
                merchantScope, List.of(PaymentStatus.CAPTURED, PaymentStatus.REFUNDED));
        long refundedVol = paymentRepository.sumAmountByMerchantAndStatuses(
                merchantScope, List.of(PaymentStatus.REFUNDED));
        long netVol = grossCaptured - refundedVol;
        double captureRate = total == 0 ? 0.0 : ((double) (captured + refunded) / total) * 100.0;

        return new PaymentSummaryMetrics(
                total, created, authorized, captured, refunded,
                grossCaptured, refundedVol, netVol,
                Math.round(captureRate * 10.0) / 10.0
        );
    }

    private void publishLifecycleEvent(Payment payment, PaymentEventType eventType, Instant occurredAt) {
        PaymentKafkaEvent event = new PaymentKafkaEvent(
                "evt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16),
                payment.getId(),
                payment.getPublicId(),
                payment.getMerchantId(),
                eventType,
                payment.getAmountCents(),
                payment.getCurrency(),
                payment.getStatus().name(),
                occurredAt,
                false
        );
        eventProducer.publish(event);
    }

    private String resolveMerchantIdForCreate(String requestedMerchantId, PayflowUserDetails actor) {
        if (actor.isAdminOrOperator()) {
            return StringUtils.hasText(requestedMerchantId) ? requestedMerchantId.trim() : "merch_acme_01";
        }
        if (StringUtils.hasText(requestedMerchantId) && !requestedMerchantId.trim().equals(actor.getMerchantId())) {
            throw new ForbiddenAccessException("Merchants cannot create payments for another merchant account");
        }
        return actor.getMerchantId();
    }

    private void enforceOwnership(Payment payment, PayflowUserDetails actor) {
        if (!actor.isAdminOrOperator() && !payment.getMerchantId().equals(actor.getMerchantId())) {
            throw new ForbiddenAccessException("Access denied to payment " + payment.getPublicId());
        }
    }

    private PaymentResponse toResponse(Payment p, boolean replayed) {
        return new PaymentResponse(
                p.getId(),
                p.getPublicId(),
                p.getMerchantId(),
                p.getCustomerEmail(),
                p.getCustomerName(),
                p.getAmountCents(),
                p.getCurrency(),
                p.getStatus(),
                p.getStatus().allowedNextStates(),
                p.getPaymentMethodBrand(),
                p.getPaymentMethodLast4(),
                p.getDescription(),
                p.getIdempotencyKey(),
                replayed,
                p.getCreatedAt(),
                p.getAuthorizedAt(),
                p.getCapturedAt(),
                p.getRefundedAt(),
                p.getUpdatedAt()
        );
    }

    private PaymentResponse withReplayedFlag(PaymentResponse r, boolean replayed) {
        return new PaymentResponse(
                r.id(), r.publicId(), r.merchantId(), r.customerEmail(), r.customerName(),
                r.amountCents(), r.currency(), r.status(), r.allowedNextStates(),
                r.paymentMethodBrand(), r.paymentMethodLast4(), r.description(),
                r.idempotencyKey(), replayed, r.createdAt(), r.authorizedAt(),
                r.capturedAt(), r.refundedAt(), r.updatedAt()
        );
    }

    private record TransitionPayload(UUID paymentId, PaymentStatus targetStatus, String reason) {}
}
