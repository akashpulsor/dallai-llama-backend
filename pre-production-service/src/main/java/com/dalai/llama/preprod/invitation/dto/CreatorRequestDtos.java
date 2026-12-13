package com.dalai.llama.preprod.invitation.dto;

import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class CreatorRequestDtos {
    private CreatorRequestDtos() {}

    /** What the couple wants: date, city, style, anything a creator should know. */
    public record AskCreatorRequest(@Size(max = 1000) String note) {}

    public record CreatorRequestView(UUID id, UUID invitationId, String status, String note, String takenByName,
                                     OffsetDateTime createdAt, OffsetDateTime takenAt) {}

    /** An open request as creators see it in the creator app: enough to decide, no contact details. */
    public record OpenRequestView(UUID id, UUID invitationId, String brideName, String groomName, String weddingCity,
                                  OffsetDateTime firstEventAt, String templateCode, String note, OffsetDateTime createdAt) {}

    /** The creator app opens the studio as the signed-in creator. */
    public record CreatorSessionRequest(@Size(max = 120) String name) {}
}
