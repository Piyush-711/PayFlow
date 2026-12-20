package com.payflow.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payflow.exception.IdempotencyConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.Supplier;

/**
 * Redis-backed idempotency manager ensuring at-most-once execution under concurrent retries.
 */
@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);
    private static final String PREFIX = "payflow:idem:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Duration recordTtl;
    private final Duration lockTtl;

    public IdempotencyService(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${payflow.idempotency.ttl-seconds:86400}") long ttlSeconds,
            @Value("${payflow.idempotency.lock-ttl-seconds:30}") long lockTtlSeconds) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.recordTtl = Duration.ofSeconds(ttlSeconds);
        this.lockTtl = Duration.ofSeconds(lockTtlSeconds);
    }

    public <T> IdempotencyResult<T> execute(
            String scope,
            String idempotencyKey,
            Object requestPayload,
            Class<T> responseType,
            Supplier<T> action) {

        if (!StringUtils.hasText(idempotencyKey)) {
            return new IdempotencyResult<>(action.get(), false);
        }

        String redisKey = PREFIX + scope + ":" + idempotencyKey.trim();
        String requestHash = hashPayload(requestPayload);
        String inProgressPayload = serializeRecord(new StoredIdempotencyRecord("IN_PROGRESS", requestHash, null));

        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(redisKey, inProgressPayload, lockTtl);
        if (Boolean.FALSE.equals(acquired)) {
            String existingRaw = redisTemplate.opsForValue().get(redisKey);
            if (existingRaw == null) {
                // Lock expired between setIfAbsent and get; try acquiring once more
                acquired = redisTemplate.opsForValue().setIfAbsent(redisKey, inProgressPayload, lockTtl);
            } else {
                StoredIdempotencyRecord existing = deserializeRecord(existingRaw);
                if (!existing.requestHash().equals(requestHash)) {
                    throw new IdempotencyConflictException(
                            "Idempotency-Key '" + idempotencyKey + "' was already used with a different request payload",
                            422);
                }
                if ("IN_PROGRESS".equals(existing.state())) {
                    throw new IdempotencyConflictException(
                            "Concurrent request already in progress for Idempotency-Key '" + idempotencyKey + "'",
                            409);
                }
                if ("COMPLETED".equals(existing.state()) && existing.responseJson() != null) {
                    log.debug("Idempotency cache HIT for key={}", redisKey);
                    T cached = deserializeResponse(existing.responseJson(), responseType);
                    return new IdempotencyResult<>(cached, true);
                }
            }
        }

        try {
            T result = action.get();
            String responseJson = serializeResponse(result);
            String completedPayload = serializeRecord(new StoredIdempotencyRecord("COMPLETED", requestHash, responseJson));
            redisTemplate.opsForValue().set(redisKey, completedPayload, recordTtl);
            return new IdempotencyResult<>(result, false);
        } catch (RuntimeException ex) {
            redisTemplate.delete(redisKey);
            throw ex;
        }
    }

    private String hashPayload(Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Failed to hash idempotency payload", e);
        }
    }

    private String serializeRecord(StoredIdempotencyRecord record) {
        try {
            return objectMapper.writeValueAsString(record);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize idempotency record", e);
        }
    }

    private StoredIdempotencyRecord deserializeRecord(String raw) {
        try {
            return objectMapper.readValue(raw, StoredIdempotencyRecord.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize idempotency record", e);
        }
    }

    private String serializeResponse(Object response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize response for idempotency cache", e);
        }
    }

    private <T> T deserializeResponse(String json, Class<T> responseType) {
        try {
            return objectMapper.readValue(json, responseType);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize cached idempotent response", e);
        }
    }

    public record IdempotencyResult<T>(T value, boolean replayed) {}

    public record StoredIdempotencyRecord(String state, String requestHash, String responseJson) {}
}
