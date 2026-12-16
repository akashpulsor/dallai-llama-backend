package com.dalai.llama.preprod.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** How one screenplay scene must look: what one person wears in it, or -- with no
 * {@code scriptCharacterId} -- the details the moment needs (henna drying, no jewellery at a haldi). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "scene_look")
public class SceneLook {

    /** PLANNED by the scene-look call and re-planned when its inputs change; CREATOR is never replaced. */
    public enum Source { PLANNED, CREATOR }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id")
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "screenplay_scene_id", nullable = false)
    private UUID screenplaySceneId;

    @Column(name = "script_character_id")
    private UUID scriptCharacterId;

    /** Null only on a creator row that gives an outfit photo and no words. */
    @Column(name = "value", columnDefinition = "text")
    private String value;

    /** A creator's outfit photo for this person in this scene; CREATOR rows only. */
    @Column(name = "outfit_bucket")
    private String outfitBucket;

    @Column(name = "outfit_object_key", length = 1024)
    private String outfitObjectKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 16)
    private Source source;

    @Column(name = "input_hash", length = 64)
    private String inputHash;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
