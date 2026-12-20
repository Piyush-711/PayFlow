package com.payflow.domain.enums;

public enum KafkaEventStatus {
    PUBLISHED,
    PROCESSED,
    RETRYING,
    DLQ,
    REPLAYED
}
