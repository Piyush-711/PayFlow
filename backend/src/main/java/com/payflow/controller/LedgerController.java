package com.payflow.controller;

import com.payflow.dto.LedgerDtos.LedgerOverviewResponse;
import com.payflow.dto.LedgerDtos.MerchantBalanceResponse;
import com.payflow.security.PayflowUserDetails;
import com.payflow.service.LedgerService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ledger")
public class LedgerController {

    private final LedgerService ledgerService;

    public LedgerController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @GetMapping("/balance")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<MerchantBalanceResponse> getBalance(
            @RequestParam(defaultValue = "USD") String currency,
            @RequestParam(required = false) String merchantId,
            @AuthenticationPrincipal PayflowUserDetails actor) {

        String scopedMerchant = actor.isAdminOrOperator() ? merchantId : actor.getMerchantId();
        MerchantBalanceResponse balance = ledgerService.getMerchantBalance(scopedMerchant, currency);
        return ResponseEntity.ok()
                .header("X-Balance-Cache", balance.cacheHit() ? "HIT" : "MISS")
                .body(balance);
    }

    @PostMapping("/balance/refresh")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<MerchantBalanceResponse> refreshBalance(
            @RequestParam(defaultValue = "USD") String currency,
            @RequestParam(required = false) String merchantId,
            @AuthenticationPrincipal PayflowUserDetails actor) {

        String scopedMerchant = actor.isAdminOrOperator() ? merchantId : actor.getMerchantId();
        ledgerService.evictMerchantBalanceCache(scopedMerchant, currency);
        MerchantBalanceResponse balance = ledgerService.getMerchantBalance(scopedMerchant, currency);
        return ResponseEntity.ok()
                .header("X-Balance-Cache", balance.cacheHit() ? "HIT" : "MISS")
                .body(balance);
    }

    @GetMapping("/overview")
    @PreAuthorize("hasAnyRole('ADMIN', 'MERCHANT', 'OPERATOR')")
    public ResponseEntity<LedgerOverviewResponse> getOverview(@AuthenticationPrincipal PayflowUserDetails actor) {
        String scope = actor.isAdminOrOperator() ? null : actor.getMerchantId();
        return ResponseEntity.ok(ledgerService.getLedgerOverview(scope));
    }
}
