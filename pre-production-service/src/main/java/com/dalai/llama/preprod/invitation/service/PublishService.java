package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.HandleCheckView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.PublishRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Turns a draft into a live link at dalaillama.in/w/&lt;handle&gt;: checks the handle, charges the
 * wallet and sets the expiry, all in one transaction. The link lives until the last event plus
 * {@code liveDaysAfterLastEvent}; it can be extended for a fee. Handles are first come, first
 * served; a taken one gets suggestions (+ year, + city, swapped names, then a short random suffix).
 */
@Service
public class PublishService {

    private final InvitationRepository invitations;
    private final InvitationService invitationService;
    private final TemplateService templates;
    private final WalletService wallet;
    private final InviteHandlePolicy policy;
    private final InviteTokens tokens;
    private final InvitationProperties properties;
    private final Clock clock;

    public PublishService(InvitationRepository invitations, InvitationService invitationService, TemplateService templates,
                          WalletService wallet, InviteHandlePolicy policy, InviteTokens tokens,
                          InvitationProperties properties, @Qualifier("invitationClock") Clock clock) {
        this.invitations = invitations;
        this.invitationService = invitationService;
        this.templates = templates;
        this.wallet = wallet;
        this.policy = policy;
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
    }

    /** Is {@code wanted} free for this invitation? Always returns suggestions built from the couple's names. */
    @Transactional(readOnly = true)
    public HandleCheckView check(UUID accountId, UUID invitationId, String wanted) {
        Invitation inv = invitationService.requireAccess(accountId, invitationId);
        String handle = policy.normalize(wanted);
        Optional<InviteHandlePolicy.Problem> problem = policy.problem(handle);
        boolean available = problem.isEmpty() && isFreeFor(handle, inv.getId());
        return new HandleCheckView(handle, available, problem.map(Enum::name).orElse(available ? null : "TAKEN"), suggestions(inv));
    }

    @Transactional
    public InvitationView publish(UUID accountId, UUID invitationId, PublishRequest request) {
        invitationService.requireOwner(accountId, invitationId); // the couple pays, never their helper
        Invitation inv = invitationService.requireEditable(accountId, invitationId);
        String handle = policy.normalize(request.handle());
        if (inv.getStatus() == InvitationStatus.PUBLISHED) {
            if (handle.equals(inv.getHandle())) return invitationService.view(inv); // repeated click
            throw InvitationException.conflict("ALREADY_PUBLISHED", "This invitation is already live at " + invitationService.url(inv));
        }
        if (!inv.getStatus().canMoveTo(InvitationStatus.PUBLISHED) || inv.getStatus() == InvitationStatus.ENDED) {
            throw InvitationException.conflict("CANNOT_PUBLISH", "This invitation can't be published; extend it instead");
        }
        requireReady(inv);
        policy.problem(handle).ifPresent(p -> {
            throw InvitationException.badRequest("BAD_HANDLE", "That link name is not allowed (" + p.name() + ")");
        });
        if (!isFreeFor(handle, inv.getId())) {
            throw InvitationException.conflict("HANDLE_TAKEN", "dalaillama.in/w/" + handle + " is taken. Try: " + String.join(", ", suggestions(inv)));
        }

        InviteTemplate template = templates.requireLive(inv.getTemplateCode(), TemplateKind.INVITATION);
        long price = properties.priceOf(ChargeAction.PUBLISH) + template.getPricePaise();
        wallet.charge(accountId, ChargeAction.PUBLISH, price, inv.getId(), "publish:" + request.idempotencyKey(),
                "Publish " + handle + (template.getPricePaise() > 0 ? " with " + template.getName() : ""));

        OffsetDateTime now = OffsetDateTime.now(clock);
        inv.setHandle(handle);
        inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setPublishedAt(now);
        inv.setExpiresAt(liveUntil(inv.getId(), now));
        inv.setUpdatedAt(now);
        try {
            invitations.saveAndFlush(inv);
        } catch (DataIntegrityViolationException race) {
            // Someone took the same handle a moment ago; the whole transaction (charge included) rolls back.
            throw InvitationException.conflict("HANDLE_TAKEN", "dalaillama.in/w/" + handle + " was just taken. Pick another.");
        }
        return invitationService.view(inv);
    }

    @Transactional
    public InvitationView extend(UUID accountId, UUID invitationId, String idempotencyKey) {
        invitationService.requireOwner(accountId, invitationId); // the couple pays, never their helper
        Invitation inv = invitationService.requireEditable(accountId, invitationId);
        if (inv.getHandle() == null) {
            throw InvitationException.conflict("NOT_PUBLISHED", "Publish the invitation first");
        }
        wallet.charge(accountId, ChargeAction.EXTEND, properties.priceOf(ChargeAction.EXTEND), inv.getId(),
                "extend:" + idempotencyKey, "Extend " + inv.getHandle() + " by " + properties.getExtendDays() + " days");
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime from = inv.getExpiresAt() == null || inv.getExpiresAt().isBefore(now) ? now : inv.getExpiresAt();
        inv.setExpiresAt(from.plusDays(properties.getExtendDays()));
        inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setUpdatedAt(now);
        return invitationService.view(invitations.save(inv));
    }

    private void requireReady(Invitation inv) {
        List<String> missing = new ArrayList<>();
        if (inv.getBrideName() == null || inv.getBrideName().isBlank()) missing.add("bride's name");
        if (inv.getGroomName() == null || inv.getGroomName().isBlank()) missing.add("groom's name");
        if (invitationService.events(inv.getId()).isEmpty()) missing.add("at least one event");
        if (!missing.isEmpty()) {
            throw InvitationException.badRequest("NOT_READY", "Add the " + String.join(", ", missing) + " before publishing");
        }
    }

    /** Last event (end, else start) + the configured days, and never less than 30 days from now. */
    private OffsetDateTime liveUntil(UUID invitationId, OffsetDateTime now) {
        OffsetDateTime lastEvent = invitationService.events(invitationId).stream()
                .map(e -> e.getEndsAt() != null ? e.getEndsAt() : e.getStartsAt())
                .max(Comparator.naturalOrder()).orElse(now);
        OffsetDateTime until = lastEvent.plusDays(properties.getLiveDaysAfterLastEvent());
        return until.isBefore(now.plusDays(30)) ? now.plusDays(30) : until;
    }

    private boolean isFreeFor(String handle, UUID invitationId) {
        return invitations.findByHandle(handle).map(other -> other.getId().equals(invitationId)).orElse(true);
    }

    private List<String> suggestions(Invitation inv) {
        Integer year = invitationService.events(inv.getId()).stream().map(InviteEvent::getStartsAt)
                .max(Comparator.naturalOrder()).map(OffsetDateTime::getYear).orElse(null);
        List<String> out = new ArrayList<>(policy.candidates(inv.getBrideName(), inv.getGroomName(), year, inv.getWeddingCity())
                .stream().filter(h -> isFreeFor(h, inv.getId())).limit(4).toList());
        List<String> base = policy.candidates(inv.getBrideName(), inv.getGroomName(), null, null);
        if (!base.isEmpty()) {
            for (int i = 0; i < 5 && out.size() < 5; i++) {
                String random = policy.normalize(base.get(0) + "-" + tokens.randomChars(3));
                if (policy.problem(random).isEmpty() && isFreeFor(random, inv.getId()) && !out.contains(random)) out.add(random);
            }
        }
        return out;
    }
}
