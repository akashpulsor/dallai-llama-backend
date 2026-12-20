package com.dalai.llama.postprod.domain.entity;

import com.dalai.llama.postprod.domain.DubMode;
import com.dalai.llama.postprod.domain.DubScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** A language version of a project's film being made, and once made, the render it produced. See V25. */
@Entity
@Table(name = "film_dub")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FilmDub {

    @Id
    @Column(name = "dub_id")
    private UUID dubId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "created_by")
    private UUID createdBy;

    /** DubLanguage code. */
    @Column(name = "language", nullable = false, length = 16)
    private String language;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 16)
    private DubMode mode;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 16)
    private DubScope scope;

    @Column(name = "lipsync_model", nullable = false, length = 128)
    private String lipsyncModel;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private FilmRenderStatus status;

    /** What the worker is doing, in words the creator reads. */
    @Column(name = "stage", length = 64)
    private String stage;

    @Column(name = "render_id")
    private UUID renderId;

    /** The film's first shot, where an OWN_VOICE recording is placed (it starts with the film). */
    @Column(name = "anchor_shot_id")
    private UUID anchorShotId;

    @Column(name = "voice_bucket", length = 128)
    private String voiceBucket;

    @Column(name = "voice_object_key", length = 1024)
    private String voiceObjectKey;

    @Column(name = "voice_seconds", precision = 10, scale = 3)
    private BigDecimal voiceSeconds;

    /** Seconds of video sent to lip-sync -- what the dub cost to sync. */
    @Column(name = "lipsync_seconds", precision = 10, scale = 3)
    private BigDecimal lipsyncSeconds;

    /** Things the creator should know about a finished dub, e.g. a part kept its original picture. */
    @Column(name = "notes")
    private String notes;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;
}
