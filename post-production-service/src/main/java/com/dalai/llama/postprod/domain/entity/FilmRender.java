package com.dalai.llama.postprod.domain.entity;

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

/** One assembly of a project into a single film -- see V7. */
@Entity
@Table(name = "film_render")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FilmRender {

    @Id
    @Column(name = "render_id")
    private UUID renderId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private FilmRenderStatus status;

    @Column(name = "shot_count")
    private Integer shotCount;

    /** Comma-separated clip version ids, so a published film can be traced to the exact cut of each
     * shot it contains. Text rather than a join table: it is written once, read by a human when
     * something looks wrong, and never queried by element. */
    @Column(name = "source_version_ids")
    private String sourceVersionIds;

    @Column(name = "width")
    private Integer width;

    @Column(name = "height")
    private Integer height;

    @Column(name = "duration_seconds", precision = 10, scale = 3)
    private BigDecimal durationSeconds;

    @Column(name = "bucket", length = 128)
    private String bucket;

    @Column(name = "object_key", length = 1024)
    private String objectKey;

    /** Whether the client's review page shows this film. Off means invisible, not undownloadable. */
    @Column(name = "published", nullable = false)
    @Builder.Default
    private boolean published = false;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "last_error")
    private String lastError;

    /** The copy stamped with the Dalaillama mark (V16), used for every upload from the platform. */
    /** The render this one is an upscaled copy of; null for a joined or uploaded film. */
    /** The language of a dubbed version (DubLanguage code); null for the film as made. */
    @Column(name = "language", length = 16)
    private String language;

    /** The creator's name for this version of the film ("Invitation", "Bridal"); null when not
     * named. Only a label: the render id is what makes a version unique -- see V26. */
    @Column(name = "version_name", length = 80)
    private String versionName;

    /** On the creator's profile as a version of its own (V28): kept stamped like a published film. */
    @Column(name = "on_profile", nullable = false)
    @lombok.Builder.Default
    private boolean onProfile = false;

    /** The film_dub that made this version; null for the film as made. */
    @Column(name = "dub_id")
    private UUID dubId;

    @Column(name = "upscaled_from_render_id")
    private UUID upscaledFromRenderId;

    @Column(name = "upscale_factor", precision = 4, scale = 2)
    private BigDecimal upscaleFactor;

    @Column(name = "stamped_object_key", length = 1024)
    private String stampedObjectKey;

    @Column(name = "stamp_status", length = 16)
    private String stampStatus;

    @Column(name = "stamp_error")
    private String stampError;

    @Column(name = "stamp_attempts", nullable = false)
    @Builder.Default
    private int stampAttempts = 0;

    @Column(name = "stamp_requested_at")
    private OffsetDateTime stampRequestedAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    /** When ffmpeg actually started, as opposed to when the film was asked for. The gap between
     * this and {@code createdAt} is time spent queued behind other films, and keeping the two apart
     * is what stops a wait estimate being built from other people's waiting. */
    @Column(name = "started_at")
    private OffsetDateTime startedAt;

    /** The effect at every join; null is a straight cut -- see V21. */
    @Enumerated(EnumType.STRING)
    @Column(name = "transition", length = 24)
    private com.dalai.llama.postprod.domain.FilmTransition transition;

    @Column(name = "transition_seconds", precision = 4, scale = 2)
    private BigDecimal transitionSeconds;

    /** How captions are burned in; null is none. */
    @Enumerated(EnumType.STRING)
    @Column(name = "caption_style", length = 24)
    private com.dalai.llama.postprod.domain.CaptionStyle captionStyle;

    /** The face captions are set in; null is each look's own. */
    @Enumerated(EnumType.STRING)
    @Column(name = "caption_font", length = 32)
    private com.dalai.llama.postprod.domain.CaptionFont captionFont;

    /** How captions enter the frame; null is each look's own. */
    @Enumerated(EnumType.STRING)
    @Column(name = "caption_motion", length = 24)
    private com.dalai.llama.postprod.domain.CaptionMotion captionMotion;

    /** Where each shot sits in the finished film, as JSON -- see {@link com.dalai.llama.postprod.service.clip.finish.FilmCut}. */
    @Column(name = "cuts")
    private String cuts;

    /** The creator's caption lines, as JSON -- see {@link com.dalai.llama.postprod.service.clip.finish.CaptionLinesCodec}. */
    @Column(name = "captions")
    private String captions;

    public boolean isPlayable() {
        return status == FilmRenderStatus.COMPLETED && bucket != null && objectKey != null;
    }
}
