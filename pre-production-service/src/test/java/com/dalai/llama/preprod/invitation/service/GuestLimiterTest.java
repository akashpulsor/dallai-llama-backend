package com.dalai.llama.preprod.invitation.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** One address opens a few guest studios an hour; the next hour it may open more. */
class GuestLimiterTest {

    private Instant now = Instant.parse("2026-12-17T10:00:00Z");
    private final Clock clock = new Clock() {
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    };

    @Test
    void capsOneAddressPerHourButNotOthers() {
        GuestLimiter limiter = new GuestLimiter(clock);
        for (int i = 0; i < GuestLimiter.PER_HOUR; i++) limiter.admit("1.2.3.4");
        assertThatThrownBy(() -> limiter.admit("1.2.3.4")).hasMessageContaining("Too many");
        assertThatCode(() -> limiter.admit("5.6.7.8")).doesNotThrowAnyException();
        now = now.plus(Duration.ofMinutes(61));
        assertThatCode(() -> limiter.admit("1.2.3.4")).doesNotThrowAnyException();
    }
}
