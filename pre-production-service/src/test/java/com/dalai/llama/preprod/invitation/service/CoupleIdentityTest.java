package com.dalai.llama.preprod.invitation.service;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Couples sign in with Keycloak (the creators' realm): the token says who they are. */
class CoupleIdentityTest {

    private static final java.util.UUID USER = java.util.UUID.randomUUID();

    private static Jwt jwt(Map<String, Object> claims) {
        java.util.Map<String, Object> all = new java.util.HashMap<>(claims);
        all.put("sub", USER.toString());
        return new Jwt("t", Instant.now(), Instant.now().plusSeconds(300), Map.of("alg", "RS256"), all);
    }

    @Test
    void theTokenSaysWhoTheCoupleIs() {
        CoupleIdentity identity = new CoupleIdentity(() -> token -> jwt(Map.of("email", " Raina@Example.com ", "email_verified", true, "name", "Raina Sahu")));
        CoupleIdentity.Couple couple = identity.require("Bearer abc");
        assertThat(couple.userId()).isEqualTo(USER);
        assertThat(couple.email()).isEqualTo("raina@example.com");
        assertThat(couple.emailVerified()).isTrue();
        assertThat(couple.name()).isEqualTo("Raina Sahu");
    }

    @Test
    void anUnverifiedEmailIsMarkedSo() {
        CoupleIdentity identity = new CoupleIdentity(() -> token -> jwt(Map.of("email", "raina@example.com", "email_verified", false)));
        assertThat(identity.require("Bearer abc").emailVerified()).isFalse();
    }

    @Test
    void aBadOrMissingTokenIsRefused() {
        CoupleIdentity identity = new CoupleIdentity(() -> token -> { throw new BadJwtException("bad signature"); });
        assertThatThrownBy(() -> identity.require("Bearer forged")).hasMessageContaining("Sign in again");
        assertThatThrownBy(() -> identity.require(null)).hasMessageContaining("Sign in first");
    }
}
