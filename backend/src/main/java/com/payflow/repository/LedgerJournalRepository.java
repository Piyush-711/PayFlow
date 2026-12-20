package com.payflow.repository;

import com.payflow.domain.entity.LedgerJournal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LedgerJournalRepository extends JpaRepository<LedgerJournal, UUID> {
    Optional<LedgerJournal> findByPaymentIdAndEventType(UUID paymentId, String eventType);
    List<LedgerJournal> findByPaymentIdOrderByCreatedAtAsc(UUID paymentId);
    List<LedgerJournal> findAllByOrderByCreatedAtDesc();
}
