package com.payflow.repository;

import com.payflow.domain.entity.KafkaEventLog;
import com.payflow.domain.enums.KafkaEventStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KafkaEventLogRepository extends JpaRepository<KafkaEventLog, UUID> {
    Optional<KafkaEventLog> findByEventId(String eventId);
    List<KafkaEventLog> findAllByOrderByCreatedAtDesc();
    List<KafkaEventLog> findByStatusOrderByCreatedAtDesc(KafkaEventStatus status);
    List<KafkaEventLog> findByPaymentIdOrderByCreatedAtAsc(UUID paymentId);
}
