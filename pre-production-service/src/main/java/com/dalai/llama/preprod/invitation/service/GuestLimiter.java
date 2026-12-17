package com.dalai.llama.preprod.invitation.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Caps how many guest studios one address opens an hour, so a script can't fill the database
 * with empty drafts. */
@Component
public class GuestLimiter extends HourlyLimiter {

    static final int PER_HOUR = 10;

    public GuestLimiter(@Qualifier("invitationClock") Clock clock) {
        super(PER_HOUR, "Too many new invitations from here. Try again in an hour.", clock);
    }
}
