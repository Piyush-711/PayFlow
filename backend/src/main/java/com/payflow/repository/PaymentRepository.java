package com.payflow.repository;

import com.payflow.domain.entity.Payment;
import com.payflow.domain.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByPublicId(String publicId);

    Optional<Payment> findByMerchantIdAndIdempotencyKey(String merchantId, String idempotencyKey);

    List<Payment> findByMerchantIdOrderByCreatedAtDesc(String merchantId);

    List<Payment> findAllByOrderByCreatedAtDesc();

    Page<Payment> findByMerchantIdOrderByCreatedAtDesc(String merchantId, Pageable pageable);

    Page<Payment> findByMerchantIdAndStatusOrderByCreatedAtDesc(String merchantId, PaymentStatus status, Pageable pageable);

    Page<Payment> findByStatusOrderByCreatedAtDesc(PaymentStatus status, Pageable pageable);

    @Query("""
        SELECT COALESCE(SUM(p.amountCents), 0) FROM Payment p
        WHERE (:merchantId IS NULL OR p.merchantId = :merchantId)
          AND p.status IN :statuses
        """)
    Long sumAmountByMerchantAndStatuses(@Param("merchantId") String merchantId,
                                        @Param("statuses") List<PaymentStatus> statuses);

    @Query("""
        SELECT COUNT(p) FROM Payment p
        WHERE (:merchantId IS NULL OR p.merchantId = :merchantId)
          AND p.status = :status
        """)
    long countByMerchantAndStatus(@Param("merchantId") String merchantId, @Param("status") PaymentStatus status);
}
