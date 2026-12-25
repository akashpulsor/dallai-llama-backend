package com.dalai.llama.preprod.invitation.repository;

import java.util.UUID;

/** A per-card count from a grouped query (functions, guests). */
public interface InvitationCount {
    UUID getInvitationId();
    long getTotal();
}
