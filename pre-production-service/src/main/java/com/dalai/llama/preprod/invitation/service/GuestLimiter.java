package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.exception.InvitationException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Caps how many guest studios one address opens an hour, so a script can't fill the database
 * with empty drafts. In memory: one pod, and a restart only forgets the last hour. */
@Component
public class GuestLimiter {

    static final int PER_HOUR = 10;
    private static final Duration WINDOW = Duration.ofHours(1);

    private final Map<String, Deque<Instant>> seen = new ConcurrentHashMap<>();
    private final Clock clock;

    public GuestLimiter(@Qualifier("invitationClock") Clock clock) {
        this.clock = clock;
    }

    public void admit(String address) {
        Instant now = clock.instant();
        Deque<Instant> times = seen.computeIfAbsent(address == null ? "?" : address, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst().isBefore(now.minus(WINDOW))) times.pollFirst();
            if (times.size() >= PER_HOUR) {
                throw InvitationException.tooMany("Too many new invitations from here. Try again in an hour.");
            }
            times.addLast(now);
        }
        if (seen.size() > 10_000) seen.entrySet().removeIf(e -> e.getValue().isEmpty());
    }
}
