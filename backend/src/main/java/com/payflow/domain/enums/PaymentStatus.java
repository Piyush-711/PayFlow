package com.payflow.domain.enums;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Strict finite state machine for PayFlow payment lifecycle.
 * Valid transitions:
 *   CREATED    -> AUTHORIZED
 *   AUTHORIZED -> CAPTURED
 *   CAPTURED   -> REFUNDED
 * All other transitions are rejected.
 */
public enum PaymentStatus {
    CREATED,
    AUTHORIZED,
    CAPTURED,
    REFUNDED;

    private static final Map<PaymentStatus, Set<PaymentStatus>> ALLOWED_TRANSITIONS = new EnumMap<>(PaymentStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(CREATED, EnumSet.of(AUTHORIZED));
        ALLOWED_TRANSITIONS.put(AUTHORIZED, EnumSet.of(CAPTURED));
        ALLOWED_TRANSITIONS.put(CAPTURED, EnumSet.of(REFUNDED));
        ALLOWED_TRANSITIONS.put(REFUNDED, EnumSet.noneOf(PaymentStatus.class));
    }

    public boolean canTransitionTo(PaymentStatus target) {
        if (target == null) {
            return false;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(this, EnumSet.noneOf(PaymentStatus.class)).contains(target);
    }

    public Set<PaymentStatus> allowedNextStates() {
        return ALLOWED_TRANSITIONS.getOrDefault(this, EnumSet.noneOf(PaymentStatus.class));
    }
}
