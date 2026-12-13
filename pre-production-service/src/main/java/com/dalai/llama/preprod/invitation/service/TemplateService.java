package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.TemplateStatus;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.CreatorTemplateRequest;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.TemplateView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InviteTemplateRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Invitation designs, portrait styles and video templates: ours (seeded) and creators'. A creator
 * template is offered to couples only after ops approve it. */
@Service
public class TemplateService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final InviteTemplateRepository templates;
    private final Clock clock;

    public TemplateService(InviteTemplateRepository templates, @Qualifier("invitationClock") Clock clock) {
        this.templates = templates;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TemplateView> catalog(TemplateKind kind) {
        return templates.findByKindAndStatusOrderBySortOrderAsc(kind, TemplateStatus.LIVE).stream().map(TemplateService::view).toList();
    }

    /** A LIVE template of the given kind, or 400. */
    @Transactional(readOnly = true)
    public InviteTemplate requireLive(String code, TemplateKind kind) {
        return templates.findByCode(code)
                .filter(t -> t.getKind() == kind && t.getStatus() == TemplateStatus.LIVE)
                .orElseThrow(() -> InvitationException.badRequest("UNKNOWN_TEMPLATE", "No " + kind.name().toLowerCase() + " template '" + code + "'"));
    }

    @Transactional(readOnly = true)
    public TemplateView view(String code) {
        return templates.findByCode(code).map(TemplateService::view).orElseThrow(() -> InvitationException.notFound("Template"));
    }

    // ---- creators ------------------------------------------------------------------------------

    @Transactional
    public TemplateView create(UUID creatorTenantId, CreatorTemplateRequest request) {
        if (templates.existsByCode(request.code())) {
            throw InvitationException.conflict("CODE_TAKEN", "A template called '" + request.code() + "' already exists");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        InviteTemplate t = new InviteTemplate();
        t.setCode(request.code());
        t.setCreatorTenantId(creatorTenantId);
        t.setStatus(TemplateStatus.DRAFT);
        t.setCreatedAt(now);
        apply(t, request);
        t.setSortOrder(1000);
        return view(templates.save(t));
    }

    @Transactional
    public TemplateView update(UUID creatorTenantId, String code, CreatorTemplateRequest request) {
        InviteTemplate t = requireOwn(creatorTenantId, code);
        if (t.getStatus() == TemplateStatus.LIVE || t.getStatus() == TemplateStatus.IN_REVIEW) {
            throw InvitationException.conflict("LOCKED", "A template in review or live cannot be edited; make a new one");
        }
        apply(t, request);
        t.setStatus(TemplateStatus.DRAFT);
        return view(templates.save(t));
    }

    @Transactional
    public TemplateView submit(UUID creatorTenantId, String code) {
        InviteTemplate t = requireOwn(creatorTenantId, code);
        if (t.getStatus() != TemplateStatus.DRAFT) {
            throw InvitationException.conflict("NOT_DRAFT", "Only a draft can be sent for review");
        }
        t.setStatus(TemplateStatus.IN_REVIEW);
        t.setUpdatedAt(OffsetDateTime.now(clock));
        return view(templates.save(t));
    }

    @Transactional(readOnly = true)
    public List<TemplateView> mine(UUID creatorTenantId) {
        return templates.findByCreatorTenantIdOrderByCreatedAtDesc(creatorTenantId).stream().map(TemplateService::view).toList();
    }

    // ---- ops -----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<TemplateView> inReview() {
        return templates.findByStatusOrderByCreatedAtAsc(TemplateStatus.IN_REVIEW).stream().map(TemplateService::view).toList();
    }

    @Transactional
    public TemplateView review(String code, boolean approve) {
        InviteTemplate t = templates.findByCode(code).orElseThrow(() -> InvitationException.notFound("Template"));
        if (t.getStatus() != TemplateStatus.IN_REVIEW) {
            throw InvitationException.conflict("NOT_IN_REVIEW", "This template is not waiting for review");
        }
        t.setStatus(approve ? TemplateStatus.LIVE : TemplateStatus.REJECTED);
        t.setUpdatedAt(OffsetDateTime.now(clock));
        return view(templates.save(t));
    }

    private InviteTemplate requireOwn(UUID creatorTenantId, String code) {
        return templates.findByCode(code)
                .filter(t -> Objects.equals(t.getCreatorTenantId(), creatorTenantId))
                .orElseThrow(() -> InvitationException.notFound("Template"));
    }

    private void apply(InviteTemplate t, CreatorTemplateRequest request) {
        t.setKind(request.kind());
        t.setName(request.name());
        t.setMood(request.mood());
        t.setDescription(request.description());
        t.setPricePaise(request.pricePaise());
        t.setSpec(request.spec().toString());
        t.setUpdatedAt(OffsetDateTime.now(clock));
    }

    static TemplateView view(InviteTemplate t) {
        return new TemplateView(t.getCode(), t.getKind(), t.getName(), t.getMood(), t.getDescription(),
                t.getPricePaise(), t.getCreatorTenantId() != null, t.getStatus(), parse(t.getSpec()));
    }

    static JsonNode parse(String spec) {
        try {
            return JSON.readTree(spec);
        } catch (JsonProcessingException e) {
            return JSON.createObjectNode();
        }
    }
}
