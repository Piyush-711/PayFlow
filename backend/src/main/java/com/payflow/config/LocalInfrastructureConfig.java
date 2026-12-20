package com.payflow.config;

import com.payflow.domain.enums.KafkaEventStatus;
import com.payflow.dto.EventDtos.PaymentKafkaEvent;
import com.payflow.kafka.PaymentEventConsumer;
import com.payflow.repository.KafkaEventLogRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local standalone runtime profile (@Profile("local")) providing in-memory Redis and Kafka
 * adapters so PayFlow can run without Docker when external brokers aren't started.
 */
@Configuration
@Profile("local")
public class LocalInfrastructureConfig {

    private record Entry(String value, Instant expiresAt) {
        boolean isExpired() {
            return expiresAt != null && Instant.now().isAfter(expiresAt);
        }
    }

    @Bean
    public StringRedisTemplate localStringRedisTemplate() {
        ConcurrentHashMap<String, Entry> store = new ConcurrentHashMap<>();

        ValueOperations<String, String> valueOps = (ValueOperations<String, String>) Proxy.newProxyInstance(
                ValueOperations.class.getClassLoader(),
                new Class<?>[]{ValueOperations.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "setIfAbsent" -> {
                        String key = (String) args[0];
                        String val = (String) args[1];
                        Duration ttl = args.length > 2 && args[2] instanceof Duration d ? d : null;
                        Instant exp = ttl != null ? Instant.now().plus(ttl) : null;
                        boolean[] acquired = {false};
                        store.compute(key, (k, existing) -> {
                            if (existing == null || existing.isExpired()) {
                                acquired[0] = true;
                                return new Entry(val, exp);
                            }
                            return existing;
                        });
                        yield acquired[0];
                    }
                    case "get" -> {
                        String key = (String) args[0];
                        Entry e = store.get(key);
                        if (e == null || e.isExpired()) {
                            store.remove(key);
                            yield null;
                        }
                        yield e.value();
                    }
                    case "set" -> {
                        String key = (String) args[0];
                        String val = (String) args[1];
                        Duration ttl = args.length > 2 && args[2] instanceof Duration d ? d : null;
                        Instant exp = ttl != null ? Instant.now().plus(ttl) : null;
                        store.put(key, new Entry(val, exp));
                        yield null;
                    }
                    default -> null;
                }
        );

        return new StringRedisTemplate() {
            @Override
            public void afterPropertiesSet() {
                // No-op in local in-memory mode
            }

            @Override
            public RedisConnectionFactory getConnectionFactory() {
                return null;
            }

            @Override
            public ValueOperations<String, String> opsForValue() {
                return valueOps;
            }

            @Override
            public Boolean delete(String key) {
                return store.remove(key) != null;
            }
        };
    }

    @Bean
    public KafkaTemplate<Object, Object> localKafkaTemplate(
            ObjectProvider<PaymentEventConsumer> consumerProvider,
            KafkaEventLogRepository eventLogRepository) {

        ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "local-kafka-dispatcher");
            t.setDaemon(true);
            return t;
        });

        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of())) {
            @Override
            public CompletableFuture<SendResult<Object, Object>> send(String topic, Object key, Object data) {
                CompletableFuture<SendResult<Object, Object>> future = new CompletableFuture<>();
                if (data instanceof PaymentKafkaEvent event) {
                    executor.submit(() -> dispatchWithRetriesAndDlq(event, consumerProvider.getObject(), eventLogRepository));
                }
                future.complete(null);
                return future;
            }
        };
    }

    private void dispatchWithRetriesAndDlq(
            PaymentKafkaEvent event,
            PaymentEventConsumer consumer,
            KafkaEventLogRepository eventLogRepository) {
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                consumer.onPaymentEvent(event);
                return;
            } catch (Exception ex) {
                int currentAttempt = attempt;
                eventLogRepository.findByEventId(event.eventId()).ifPresent(entry -> {
                    entry.setRetryCount(currentAttempt);
                    entry.setStatus(KafkaEventStatus.RETRYING);
                    entry.setLastError(ex.getMessage());
                    entry.setUpdatedAt(Instant.now());
                    eventLogRepository.save(entry);
                });
                try {
                    Thread.sleep(250L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        consumer.onDeadLetterEvent(event);
    }
}
