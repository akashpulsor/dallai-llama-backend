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
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** A section of a clip edited by a video-to-video model -- see V24. */
@Entity
@Table(name = "section_edit")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SectionEdit {

    @Id
    @Column(name = "edit_id")
    private UUID editId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "created_by")
    private UUID createdBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private FilmRenderStatus status;

    @Column(name = "model", nullable = false, length = 200)
    private String model;

    @Column(name = "prompt", nullable = false)
    private String prompt;

    @Column(name = "keep_audio", nullable = false)
    private boolean keepAudio;

    /** Where the section sits in the creator's video; recorded for tracing, the section file IS the cut. */
    @Column(name = "start_seconds", precision = 10, scale = 3)
    private BigDecimal startSeconds;

    @Column(name = "end_seconds", precision = 10, scale = 3)
    private BigDecimal endSeconds;

    @Column(name = "bucket", nullable = false, length = 128)
    private String bucket;

    @Column(name = "section_object_key", nullable = false, length = 1024)
    private String sectionObjectKey;

    @Column(name = "reference_object_keys")
    private String referenceObjectKeys;

    @Column(name = "result_object_key", length = 1024)
    private String resultObjectKey;

    @Column(name = "duration_seconds", precision = 10, scale = 3)
    private BigDecimal durationSeconds;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    /** The reference images, in @Image1, @Image2 order. */
    public List<String> referenceKeys() {
        if (referenceObjectKeys == null || referenceObjectKeys.isBlank()) return List.of();
        return Arrays.stream(referenceObjectKeys.split(",")).filter(key -> !key.isBlank()).toList();
    }
}
