package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.JobStatus;

@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_portrait_job")
public class PortraitJob {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "invitation_id", nullable = false) private UUID invitationId;
    @Column(name = "style_code", nullable = false) private String styleCode;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private JobStatus status;
    /** Comma-separated media ids. */
    @Column(name = "source_media_ids", nullable = false) private String sourceMediaIds;
    @Column(name = "output_media_ids") private String outputMediaIds;
    private String error;
    @Column(name = "cost_paise", nullable = false) private long costPaise;
    /** The wallet charge to refund if the job fails. */
    @Column(name = "charge_entry_id") private UUID chargeEntryId;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "finished_at") private OffsetDateTime finishedAt;
}
