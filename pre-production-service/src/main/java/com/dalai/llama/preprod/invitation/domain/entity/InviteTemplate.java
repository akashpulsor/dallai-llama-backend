package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.TemplateStatus;

/** An invitation design, AI portrait style or video template; ours or a creator's. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_template")
public class InviteTemplate {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false, unique = true) private String code;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private TemplateKind kind;
    @Column(nullable = false) private String name;
    private String mood;
    private String description;
    @Column(name = "price_paise", nullable = false) private long pricePaise;
    @Column(name = "creator_tenant_id") private UUID creatorTenantId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private TemplateStatus status;
    @Column(nullable = false) private String spec;
    @Column(name = "sort_order", nullable = false) private int sortOrder;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false) private OffsetDateTime updatedAt;
}
