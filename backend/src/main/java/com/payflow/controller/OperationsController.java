package com.payflow.controller;

import com.payflow.dto.EventDtos.EventPipelineStatusResponse;
import com.payflow.dto.EventDtos.KafkaEventLogDto;
import com.payflow.dto.EventDtos.ReconciliationRunDto;
import com.payflow.security.PayflowUserDetails;
import com.payflow.service.EventPipelineService;
import com.payflow.service.ReconciliationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/ops")
public class OperationsController {

    private final EventPipelineService eventPipelineService;
    private final ReconciliationService reconciliationService;

    public OperationsController(
            EventPipelineService eventPipelineService,
            ReconciliationService reconciliationService) {
        this.eventPipelineService = eventPipelineService;
        this.reconciliationService = reconciliationService;
    }

    @GetMapping("/events")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'MERCHANT')")
    public ResponseEntity<EventPipelineStatusResponse> getEventPipeline() {
        return ResponseEntity.ok(eventPipelineService.getPipelineStatus());
    }

    @PostMapping("/events/simulate-failure")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<Map<String, Boolean>> setFailureSimulation(@RequestParam boolean enabled) {
        boolean current = eventPipelineService.toggleFailureSimulation(enabled);
        return ResponseEntity.ok(Map.of("simulateFailureEnabled", current));
    }

    @PostMapping("/events/{logId}/replay")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<KafkaEventLogDto> replayEvent(@PathVariable UUID logId) {
        return ResponseEntity.ok(eventPipelineService.replayDlqEvent(logId));
    }

    @PostMapping("/reconciliation/run")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<ReconciliationRunDto> runReconciliation(@AuthenticationPrincipal PayflowUserDetails actor) {
        return ResponseEntity.ok(reconciliationService.runReconciliation(actor.getEmail()));
    }

    @GetMapping("/reconciliation/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR', 'MERCHANT')")
    public ResponseEntity<List<ReconciliationRunDto>> getReconciliationHistory() {
        return ResponseEntity.ok(reconciliationService.getReconciliationHistory());
    }
}
