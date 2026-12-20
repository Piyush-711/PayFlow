package com.payflow.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.exception.IdempotencyConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private ObjectMapper objectMapper;
    private IdempotencyService idempotencyService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        idempotencyService = new IdempotencyService(redisTemplate, objectMapper, 86400, 30);
    }

    @Test
    void firstExecutionAcquiresLockRunsActionAndCachesResponse() {
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

        SamplePayload req = new SamplePayload("alice@example.com", 2500L);
        AtomicInteger executions = new AtomicInteger(0);

        var result = idempotencyService.execute("merch_1:CREATE", "key-001", req, SampleResponse.class, () -> {
            executions.incrementAndGet();
            return new SampleResponse("pay_1", "CREATED");
        });

        assertThat(result.replayed()).isFalse();
        assertThat(result.value().id()).isEqualTo("pay_1");
        assertThat(executions.get()).isEqualTo(1);
        verify(valueOperations).set(eq("payflow:idem:merch_1:CREATE:key-001"), contains("COMPLETED"), eq(Duration.ofSeconds(86400)));
    }

    @Test
    void duplicateRetryReplaysCachedResponseWithoutReexecuting() throws Exception {
        SamplePayload req = new SamplePayload("alice@example.com", 2500L);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenReturn(true)
                .thenReturn(false);

        // Capture what was saved on first call
        final String[] savedCompletedJson = new String[1];
        doAnswer(inv -> {
            savedCompletedJson[0] = inv.getArgument(1);
            return null;
        }).when(valueOperations).set(anyString(), anyString(), any(Duration.class));

        AtomicInteger executions = new AtomicInteger(0);
        idempotencyService.execute("merch_1:CREATE", "key-002", req, SampleResponse.class, () -> {
            executions.incrementAndGet();
            return new SampleResponse("pay_2", "CREATED");
        });

        when(valueOperations.get("payflow:idem:merch_1:CREATE:key-002")).thenReturn(savedCompletedJson[0]);

        var replayResult = idempotencyService.execute("merch_1:CREATE", "key-002", req, SampleResponse.class, () -> {
            executions.incrementAndGet();
            return new SampleResponse("pay_should_not_run", "CREATED");
        });

        assertThat(replayResult.replayed()).isTrue();
        assertThat(replayResult.value().id()).isEqualTo("pay_2");
        assertThat(executions.get()).isEqualTo(1);
    }

    @Test
    void concurrentInProgressRequestThrows409Conflict() throws Exception {
        SamplePayload req = new SamplePayload("bob@example.com", 1000L);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true, false);

        final String[] capturedInProgress = new String[1];
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv -> {
            if (capturedInProgress[0] == null) {
                capturedInProgress[0] = inv.getArgument(1);
                return false;
            }
            return false;
        });
        // Build an IN_PROGRESS record with matching hash
        idempotencyService.execute("scope", "k", req, SampleResponse.class, () -> new SampleResponse("p", "CREATED"));
        // Instead, test explicitly using the captured IN_PROGRESS value from first call
        reset(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv -> {
            capturedInProgress[0] = inv.getArgument(1);
            return false;
        });
        when(valueOperations.get(anyString())).thenAnswer(inv -> capturedInProgress[0]);

        assertThatThrownBy(() -> idempotencyService.execute(
                "merch_1:CREATE", "key-concurrent", req, SampleResponse.class,
                () -> new SampleResponse("x", "CREATED")))
                .isInstanceOf(IdempotencyConflictException.class)
                .extracting(ex -> ((IdempotencyConflictException) ex).getHttpStatus())
                .isEqualTo(409);
    }

    @Test
    void reusedKeyWithDifferentPayloadThrows422Conflict() throws Exception {
        SamplePayload firstReq = new SamplePayload("alice@example.com", 2500L);
        SamplePayload modifiedReq = new SamplePayload("alice@example.com", 9900L);

        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true, false);
        final String[] completedRecord = new String[1];
        doAnswer(inv -> {
            completedRecord[0] = inv.getArgument(1);
            return null;
        }).when(valueOperations).set(anyString(), anyString(), any(Duration.class));

        idempotencyService.execute("merch_1:CREATE", "key-mismatch", firstReq, SampleResponse.class,
                () -> new SampleResponse("pay_1", "CREATED"));

        when(valueOperations.get("payflow:idem:merch_1:CREATE:key-mismatch")).thenReturn(completedRecord[0]);

        assertThatThrownBy(() -> idempotencyService.execute(
                "merch_1:CREATE", "key-mismatch", modifiedReq, SampleResponse.class,
                () -> new SampleResponse("pay_2", "CREATED")))
                .isInstanceOf(IdempotencyConflictException.class)
                .extracting(ex -> ((IdempotencyConflictException) ex).getHttpStatus())
                .isEqualTo(422);
    }

    @Test
    void exceptionReleasesLockSoCallerCanRetry() {
        SamplePayload req = new SamplePayload("alice@example.com", 1500L);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

        assertThatThrownBy(() -> idempotencyService.execute(
                "merch_1:CREATE", "key-fail", req, SampleResponse.class,
                () -> {
                    throw new IllegalStateException("DB timeout");
                }))
                .isInstanceOf(IllegalStateException.class);

        verify(redisTemplate).delete("payflow:idem:merch_1:CREATE:key-fail");
    }

    record SamplePayload(String email, long amount) {}
    record SampleResponse(String id, String status) {}
}
