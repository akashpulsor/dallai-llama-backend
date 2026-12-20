package com.dalai.llama.postprod.domain.entity;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.FrameExtractionStatus;
import com.dalai.llama.postprod.domain.SoundLayerKind;
import com.dalai.llama.postprod.domain.SoundLayerSource;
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

/** A piece of music or a sound effect placed on the film's timeline, anchored to a shot. See V14. */
@Entity
@Table(name = "sound_layer")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SoundLayer {

    @Id
    @Column(name = "layer_id")
    private UUID layerId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    /** The shot it is anchored to; it moves with the shot when shots are reordered. */
    @Column(name = "shot_id", nullable = false)
    private UUID shotId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16)
    private SoundLayerKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 16)
    private SoundLayerSource source;

    /** What it was generated from: the description of a cue or effect, or the words of a dialogue
     * line (also its caption). For an upload, only a dialogue line's words, if given. */
    @Column(name = "prompt")
    private String prompt;

    @Column(name = "bucket")
    private String bucket;

    @Column(name = "object_key")
    private String objectKey;

    /** Dialogue only: the provider voice that speaks the line (an ElevenLabs voice id). */
    @Column(name = "voice_id", length = 128)
    private String voiceId;

    /** Dialogue only: how the line is delivered -- "joyful", "tender", "excited"... */
    @Column(name = "emotion", length = 32)
    private String emotion;

    /** Dialogue only: burn the line's words in while it is spoken. */
    @Column(name = "captioned", nullable = false)
    private boolean captioned;

    /** The caption's own look and face; null is the film's. */
    @Enumerated(EnumType.STRING)
    @Column(name = "caption_style", length = 24)
    private CaptionStyle captionStyle;

    @Enumerated(EnumType.STRING)
    @Column(name = "caption_font", length = 32)
    private CaptionFont captionFont;

    /** Where the caption sits, how big, and its colour (#RRGGBB); null is the look's own. */
    @Enumerated(EnumType.STRING)
    @Column(name = "caption_position", length = 16)
    private com.dalai.llama.postprod.domain.CaptionPosition captionPosition;

    @Enumerated(EnumType.STRING)
    @Column(name = "caption_size", length = 8)
    private com.dalai.llama.postprod.domain.CaptionSize captionSize;

    @Column(name = "caption_colour", length = 7)
    private String captionColour;

    /** Music only: the length asked for, held until the worker generates it. */
    @Column(name = "requested_seconds")
    private Integer requestedSeconds;

    @Column(name = "duration_seconds")
    private BigDecimal durationSeconds;

    /** Where it starts, from the start of its shot. May run past the shot's end. */
    @Column(name = "offset_ms", nullable = false)
    private int offsetMs;

    @Column(name = "volume_db", nullable = false)
    private BigDecimal volumeDb;

    @Column(name = "fade_in_ms", nullable = false)
    private int fadeInMs;

    @Column(name = "fade_out_ms", nullable = false)
    private int fadeOutMs;

    /** In the film or not. Off keeps it, so it can be switched back on without regenerating. */
    @Column(name = "included", nullable = false)
    private boolean included;

    /** QUEUED until the worker has generated or checked the audio and stored it; only COMPLETED
     * layers are mixed into the film. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private FrameExtractionStatus status;

    /** Why preparing it failed, in words the creator can act on. */
    @Column(name = "error")
    private String error;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
