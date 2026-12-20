package com.payflow.security;

import com.payflow.domain.enums.Role;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenProviderTest {

    @Test
    void generatesAndValidatesJwtWithClaims() {
        JwtTokenProvider provider = new JwtTokenProvider(
                "payflow-test-256-bit-signing-key-for-unit-tests-only-2026-secure",
                3600_000L
        );
        PayflowUserDetails user = new PayflowUserDetails(
                UUID.randomUUID(), "merchant@acme.io", "hash", "Marcus Chen", Role.MERCHANT, "merch_acme_01");

        String token = provider.generateToken(user);

        assertThat(provider.validateToken(token)).isTrue();
        assertThat(provider.extractEmail(token)).isEqualTo("merchant@acme.io");
        assertThat(provider.parseClaims(token).get("role", String.class)).isEqualTo("MERCHANT");
        assertThat(provider.parseClaims(token).get("merchantId", String.class)).isEqualTo("merch_acme_01");
        assertThat(provider.validateToken(token + "tampered")).isFalse();
    }
}
