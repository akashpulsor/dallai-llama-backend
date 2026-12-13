package com.dalai.llama.preprod.invitation.domain;

import java.util.Map;
import java.util.Set;

/** Lifecycle of an invitation. All allowed moves live here, so no service flips a status by hand. */
public enum InvitationStatus {
    DRAFT, PUBLISHED, ENDED, TAKEN_DOWN;

    private static final Map<InvitationStatus, Set<InvitationStatus>> ALLOWED = Map.of(
            DRAFT, Set.of(PUBLISHED, TAKEN_DOWN),
            PUBLISHED, Set.of(ENDED, TAKEN_DOWN),
            ENDED, Set.of(PUBLISHED, TAKEN_DOWN),   // ENDED -> PUBLISHED is a paid extension
            TAKEN_DOWN, Set.of());

    public boolean canMoveTo(InvitationStatus next) {
        return ALLOWED.get(this).contains(next);
    }
}
