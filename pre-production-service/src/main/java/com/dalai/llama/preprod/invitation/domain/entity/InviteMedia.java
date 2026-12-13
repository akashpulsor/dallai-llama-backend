package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.MediaKind;

@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_media")
public class InviteMedia {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "invitation_id", nullable = false) private UUID invitationId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private MediaKind kind;
    @Column(nullable = false) private String bucket;
    @Column(name = "object_key", nullable = false) private String objectKey;
    @Column(name = "content_type", nullable = false) private String contentType;
    @Column(name = "size_bytes", nullable = false) private long sizeBytes;
    private String caption;
    @Column(name = "sort_order", nullable = false) private int sortOrder;
    /** When the uploader confirmed the faces in this photo are theirs or consented (needed for AI portraits). */
    @Column(name = "consent_at") private OffsetDateTime consentAt;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
}
