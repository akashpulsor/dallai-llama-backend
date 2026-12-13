package com.dalai.llama.preprod.invitation.repository;

import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.TemplateStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InviteTemplateRepository extends JpaRepository<InviteTemplate, UUID> {
    List<InviteTemplate> findByKindAndStatusOrderBySortOrderAsc(TemplateKind kind, TemplateStatus status);

    List<InviteTemplate> findByStatusOrderByCreatedAtAsc(TemplateStatus status);

    List<InviteTemplate> findByCreatorTenantIdOrderByCreatedAtDesc(UUID creatorTenantId);

    Optional<InviteTemplate> findByCode(String code);

    boolean existsByCode(String code);
}
