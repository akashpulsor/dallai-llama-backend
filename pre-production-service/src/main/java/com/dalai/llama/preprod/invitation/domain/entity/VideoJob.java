package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.JobStatus;

@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_video_job")
public class VideoJob {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "invitation_id", nullable = false) private UUID invitationId;
    @Column(name = "template_code", nullable = false) private String templateCode;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private JobStatus status;
    @Column(name = "output_media_id") private UUID outputMediaId;
    private String error;
    @Column(name = "cost_paise", nullable = false) private long costPaise;
    /** The wallet charge to refund if the job fails. */
    @Column(name = "charge_entry_id") private UUID chargeEntryId;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "finished_at") private OffsetDateTime finishedAt;
}
