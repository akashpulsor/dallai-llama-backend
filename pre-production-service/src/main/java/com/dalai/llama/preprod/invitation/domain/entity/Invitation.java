package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.FamilyMember;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;

import java.util.ArrayList;
import java.util.List;

@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_invitation")
public class Invitation {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "account_id", nullable = false) private UUID accountId;
    @Column(name = "template_code", nullable = false) private String templateCode;
    private String palette;
    /** Comma-separated language codes, first one leads (e.g. "gu,en"). */
    @Column(nullable = false) private String languages;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private InvitationStatus status;
    private String handle;
    @Column(name = "bride_name") private String brideName;
    @Column(name = "groom_name") private String groomName;
    @Convert(converter = FamilyListConverter.class) @Column(name = "bride_family") private List<FamilyMember> brideFamily = new ArrayList<>();
    @Convert(converter = FamilyListConverter.class) @Column(name = "groom_family") private List<FamilyMember> groomFamily = new ArrayList<>();
    private String story;
    private String hashtag;
    @Column(name = "wedding_city") private String weddingCity;
    @Column(name = "cover_media_id") private UUID coverMediaId;
    /** What the couple paid for; null until they pay. */
    @Enumerated(EnumType.STRING) private com.dalai.llama.preprod.invitation.domain.CardPlan plan;
    /** The composed look on top of the design (JSON). */
    private String design;
    @Column(name = "published_at") private OffsetDateTime publishedAt;
    @Column(name = "expires_at") private OffsetDateTime expiresAt;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false) private OffsetDateTime updatedAt;

    /** ENDED is derived from the clock so no scheduler is needed: a published link past its
     * expiry reads as ended everywhere. */
    public InvitationStatus effectiveStatus(OffsetDateTime now) {
        if (status == InvitationStatus.PUBLISHED && expiresAt != null && now.isAfter(expiresAt)) {
            return InvitationStatus.ENDED;
        }
        return status;
    }
}
