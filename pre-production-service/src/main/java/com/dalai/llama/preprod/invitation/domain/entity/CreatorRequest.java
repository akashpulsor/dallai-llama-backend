package com.dalai.llama.preprod.invitation.domain.entity;

import com.dalai.llama.preprod.invitation.domain.CreatorRequestStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A couple asked for a creator to make their card. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_creator_request")
public class CreatorRequest {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "invitation_id", nullable = false) private UUID invitationId;
    private String note;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private CreatorRequestStatus status;
    @Column(name = "taken_by_account_id") private UUID takenByAccountId;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "taken_at") private OffsetDateTime takenAt;
}
