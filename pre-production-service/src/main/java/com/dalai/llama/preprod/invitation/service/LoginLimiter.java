package com.dalai.llama.preprod.invitation.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Password sign-ins per email an hour, so nobody can guess a password by trying many. */
@Component
public class LoginLimiter extends HourlyLimiter {

    static final int PER_HOUR = 10;

    public LoginLimiter(@Qualifier("invitationClock") Clock clock) {
        super(PER_HOUR, "Too many tries for this email. Try again in an hour, or sign in with a mailed code.", clock);
    }
}
