package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.AccountRelation;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.FamilyMember;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.EventView;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The ops dashboard's Cards and Uploads tabs: every card (live or still a draft) and every file
 * people put on one, to see what the studio is used for. Read-only. */
public final class AdminCardDtos {
    private AdminCardDtos() {}

    /** Who made the card: guest accounts have only what they typed (often just a phone). */
    public record OwnerView(UUID id, boolean guest, String name, String email, String phone, AccountRelation relation) {}

    /** One row of the Cards tab: how far the card got. */
    public record CardRow(UUID id, InvitationStatus status, CardPlan plan, String templateCode, String palette,
                          String brideName, String groomName, String weddingCity, String url,
                          OffsetDateTime createdAt, OffsetDateTime updatedAt, OffsetDateTime publishedAt,
                          long functions, long photos, long songs, long guests, int aiSongsMade, OwnerView owner) {}

    /** One card opened: everything on it, files with links to look at and listen to. */
    public record CardDetail(CardRow card, List<String> languages, List<FamilyMember> brideFamily,
                             List<FamilyMember> groomFamily, String story, String hashtag,
                             List<EventView> events, List<UploadView> files) {}

    /** One uploaded file; the card it sits on, so the Uploads tab can say whose it is. */
    public record UploadView(UUID id, UUID invitationId, MediaKind kind, String contentType, long sizeBytes,
                             String url, OffsetDateTime createdAt, String brideName, String groomName,
                             InvitationStatus cardStatus) {}
}
