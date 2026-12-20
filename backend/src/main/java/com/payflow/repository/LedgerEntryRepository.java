package com.payflow.repository;

import com.payflow.domain.entity.LedgerEntry;
import com.payflow.domain.enums.EntryType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    List<LedgerEntry> findAllByOrderByCreatedAtDesc();

    List<LedgerEntry> findByJournalId(UUID journalId);

    List<LedgerEntry> findByPaymentIdOrderByCreatedAtAsc(UUID paymentId);

    @Query("""
        SELECT COALESCE(SUM(CASE WHEN e.entryType = 'CREDIT' THEN e.amountCents ELSE -e.amountCents END), 0)
        FROM LedgerEntry e
        WHERE e.accountId = :accountId
        """)
    Long calculateNetBalanceForAccount(@Param("accountId") UUID accountId);

    @Query("""
        SELECT COALESCE(SUM(e.amountCents), 0)
        FROM LedgerEntry e
        WHERE e.entryType = :entryType
        """)
    Long sumAllByEntryType(@Param("entryType") EntryType entryType);
}
