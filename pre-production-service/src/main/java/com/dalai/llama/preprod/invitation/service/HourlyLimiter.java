package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.exception.InvitationException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** At most {@code perHour} tries per key in any hour. In memory: one pod, and a restart only
 * forgets the last hour. */
abstract class HourlyLimiter {

    private static final Duration WINDOW = Duration.ofHours(1);

    private final Map<String, Deque<Instant>> seen = new ConcurrentHashMap<>();
    private final int perHour;
    private final String message;
    private final Clock clock;

    HourlyLimiter(int perHour, String message, Clock clock) {
        this.perHour = perHour;
        this.message = message;
        this.clock = clock;
    }

    public void admit(String key) {
        Instant now = clock.instant();
        Deque<Instant> times = seen.computeIfAbsent(key == null ? "?" : key, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst().isBefore(now.minus(WINDOW))) times.pollFirst();
            if (times.size() >= perHour) throw InvitationException.tooMany(message);
            times.addLast(now);
        }
        if (seen.size() > 10_000) seen.entrySet().removeIf(e -> e.getValue().isEmpty());
    }
}
