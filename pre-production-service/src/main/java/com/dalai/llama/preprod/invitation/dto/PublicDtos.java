package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.FamilyMember;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;

import java.time.OffsetDateTime;
import java.util.List;

/** What a guest's browser receives. No guest list, no phone numbers, no other guests. */
public final class PublicDtos {
    private PublicDtos() {}

    public record PublicGuestView(String name, int partySize, List<GuestDtos.RsvpView> rsvps) {}

    public record PublicInvitationView(
            String handle, InvitationStatus status, StudioDtos.TemplateView template, String palette,
            List<String> languages, String brideName, String groomName, List<FamilyMember> brideFamily,
            List<FamilyMember> groomFamily, String story, String hashtag, String weddingCity,
            InvitationDtos.MediaView cover, List<InvitationDtos.MediaView> photos,
            List<InvitationDtos.EventView> events, PublicGuestView guest, OffsetDateTime expiresAt,
            com.fasterxml.jackson.databind.JsonNode design,
            // The card's song (AI-made or their own); plays while guests look through the card.
            InvitationDtos.MediaView music,
            // The couple's invitation video (made by our team), shown at the top of the card.
            InvitationDtos.MediaView video,
            // FREE: the page shows our stamp and promotions; a paid plan shows neither.
            com.dalai.llama.preprod.invitation.domain.CardPlan plan) {}
}
