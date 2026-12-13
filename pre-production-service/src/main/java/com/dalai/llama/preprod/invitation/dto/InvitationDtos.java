package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.EventType;
import com.dalai.llama.preprod.invitation.domain.FamilyMember;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class InvitationDtos {
    private InvitationDtos() {}

    public record CreateInvitationRequest(
            @NotBlank String templateCode,
            @Size(max = 30) String palette,
            @Size(max = 5) List<@LanguageCode String> languages,
            // The creator whose shared design link the couple came from: they join the card as its helper.
            UUID via) {}

    /** All fields optional: only non-null ones change. */
    public record UpdateInvitationRequest(
            String templateCode,
            @Size(max = 30) String palette,
            @Size(max = 5) List<@LanguageCode String> languages,
            @Size(max = 80) String brideName,
            @Size(max = 80) String groomName,
            @Size(max = 20) List<@Valid FamilyMember> brideFamily,
            @Size(max = 20) List<@Valid FamilyMember> groomFamily,
            @Size(max = 2000) String story,
            @Size(max = 60) String hashtag,
            @Size(max = 60) String weddingCity,
            UUID coverMediaId,
            /** The composed look: sections, headings, fonts, colours. Replaces the stored one. */
            com.fasterxml.jackson.databind.JsonNode design) {}

    public record EventOrderRequest(@jakarta.validation.constraints.NotNull
                                    @jakarta.validation.constraints.Size(max = 50) List<UUID> eventIds) {}

    public record EventRequest(
            @NotNull EventType type,
            @NotBlank @Size(max = 80) String title,
            @NotNull OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            @Size(max = 120) String venueName,
            @Size(max = 300) String venueAddress,
            @Size(max = 500) String mapUrl,
            @Size(max = 120) String dressCode,
            @Size(max = 500) String note,
            Integer sortOrder) {}

    public record EventView(UUID id, EventType type, String title, OffsetDateTime startsAt, OffsetDateTime endsAt,
                            String venueName, String venueAddress, String mapUrl, String dressCode, String note,
                            int sortOrder) {}

    public record MediaView(UUID id, MediaKind kind, String url, String caption, int sortOrder) {}

    public record GroupView(UUID id, String name, Set<UUID> eventIds, long guestCount) {}

    public record InvitationView(
            UUID id, InvitationStatus status, String handle, String url, String templateCode, String palette,
            List<String> languages, String brideName, String groomName, List<FamilyMember> brideFamily,
            List<FamilyMember> groomFamily, String story, String hashtag, String weddingCity, UUID coverMediaId,
            OffsetDateTime publishedAt, OffsetDateTime expiresAt, List<EventView> events, List<GroupView> groups,
            long guestCount, List<MediaView> media, UUID ownerAccountId, List<MemberDtos.MemberView> members,
            com.fasterxml.jackson.databind.JsonNode design,
            /** What the couple paid for (LINK or GUESTS); null until they pay. */
            com.dalai.llama.preprod.invitation.domain.CardPlan plan) {}

    public record InvitationSummaryView(UUID id, InvitationStatus status, String handle, String url,
                                        String templateCode, String brideName, String groomName,
                                        OffsetDateTime expiresAt, OffsetDateTime updatedAt, UUID ownerAccountId) {}

    public record HandleCheckView(String handle, boolean available, String problem, List<String> suggestions) {}

    public record PublishRequest(@NotBlank @Size(max = 48) String handle, @NotBlank @Size(max = 100) String idempotencyKey) {}

}
