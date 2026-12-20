package com.dalai.llama.postprod.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;

/** One dialogue line in another language, and its voiced audio once made. See V25. */
@Entity
@Table(name = "dialogue_translation")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DialogueTranslation {

    @Id
    @Column(name = "translation_id")
    private UUID translationId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "layer_id", nullable = false)
    private UUID layerId;

    @Column(name = "language", nullable = false, length = 16)
    private String language;

    @Column(name = "text", nullable = false)
    private String text;

    /** The original line as it read when this was translated. */
    @Column(name = "source_text", nullable = false)
    private String sourceText;

    @Column(name = "bucket", length = 128)
    private String bucket;

    @Column(name = "object_key", length = 1024)
    private String objectKey;

    @Column(name = "voiced_text")
    private String voicedText;

    @Column(name = "voiced_voice_id", length = 128)
    private String voicedVoiceId;

    @Column(name = "duration_seconds", precision = 10, scale = 3)
    private BigDecimal durationSeconds;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    /** Whether the stored audio says these words in this voice. */
    public boolean voicedAs(String voiceId) {
        return objectKey != null && Objects.equals(voicedText, text) && Objects.equals(voicedVoiceId, voiceId);
    }
}
