package com.payflow.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.domain.enums.PaymentStatus;
import com.payflow.domain.enums.Role;
import com.payflow.dto.PaymentDtos.CreatePaymentRequest;
import com.payflow.dto.PaymentDtos.PaymentResponse;
import com.payflow.exception.InvalidPaymentStateException;
import com.payflow.security.JwtAuthenticationFilter;
import com.payflow.security.JwtTokenProvider;
import com.payflow.security.PayflowUserDetails;
import com.payflow.security.PayflowUserDetailsService;
import com.payflow.security.SecurityConfig;
import com.payflow.service.EventPipelineService;
import com.payflow.service.IdempotencyService;
import com.payflow.service.PaymentService;
import com.payflow.service.ReconciliationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {PaymentController.class, OperationsController.class})
@Import({SecurityConfig.class, JwtAuthenticationFilter.class})
@ActiveProfiles("test")
class PaymentControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private PaymentService paymentService;
    @MockitoBean private EventPipelineService eventPipelineService;
    @MockitoBean private ReconciliationService reconciliationService;
    @MockitoBean private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private PayflowUserDetailsService userDetailsService;

    private PayflowUserDetails merchantUser() {
        return new PayflowUserDetails(
                UUID.randomUUID(), "merchant@acme.io", "hash", "Marcus", Role.MERCHANT, "merch_acme_01");
    }

    private PayflowUserDetails adminUser() {
        return new PayflowUserDetails(
                UUID.randomUUID(), "admin@payflow.dev", "hash", "Elena", Role.ADMIN, null);
    }

    @Test
    void unauthenticatedRequestsReturn401() throws Exception {
        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createPaymentReturns201AndIdempotencyHeader() throws Exception {
        CreatePaymentRequest req = new CreatePaymentRequest(
                "buyer@example.com", "Alice", 4500L, "USD", "Visa", "4242", "Order #1", null);
        PaymentResponse resp = new PaymentResponse(
                UUID.randomUUID(), "pay_123", "merch_acme_01", "buyer@example.com", "Alice",
                4500L, "USD", PaymentStatus.CREATED, Set.of(PaymentStatus.AUTHORIZED),
                "Visa", "4242", "Order #1", "idem-1", false,
                Instant.now(), null, null, null, Instant.now());

        when(paymentService.createPayment(any(), eq("idem-1"), any()))
                .thenReturn(new IdempotencyService.IdempotencyResult<>(resp, false));

        mockMvc.perform(post("/api/v1/payments")
                        .with(user(merchantUser()))
                        .header("Idempotency-Key", "idem-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Idempotency-Replayed", "false"))
                .andExpect(jsonPath("$.publicId").value("pay_123"))
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    void invalidTransitionReturns409Conflict() throws Exception {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.transitionPayment(eq(paymentId), eq(PaymentStatus.CAPTURED), any(), any(), any()))
                .thenThrow(new InvalidPaymentStateException("Invalid state transition from CREATED to CAPTURED"));

        mockMvc.perform(post("/api/v1/payments/" + paymentId + "/capture")
                        .with(user(merchantUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    void merchantCannotTriggerAdminReconciliationEndpoint() throws Exception {
        mockMvc.perform(post("/api/v1/ops/reconciliation/run")
                        .with(user(merchantUser())))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanTriggerReconciliationEndpoint() throws Exception {
        mockMvc.perform(post("/api/v1/ops/reconciliation/run")
                        .with(user(adminUser())))
                .andExpect(status().isOk());
    }
}
