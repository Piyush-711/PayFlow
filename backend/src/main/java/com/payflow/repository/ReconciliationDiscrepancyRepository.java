package com.payflow.repository;

import com.payflow.domain.entity.ReconciliationDiscrepancy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReconciliationDiscrepancyRepository extends JpaRepository<ReconciliationDiscrepancy, UUID> {
    List<ReconciliationDiscrepancy> findByRunId(UUID runId);
}
