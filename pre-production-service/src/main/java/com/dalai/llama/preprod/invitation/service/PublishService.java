package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.HandleCheckView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.PublishRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Turns a paid card into a live link at dalaillama.in/w/&lt;handle&gt;: checks the handle and sets the
 * expiry. The money is taken before this, by PaymentService (Razorpay), never from the wallet. The link lives until the last event plus
 * {@code liveDaysAfterLastEvent}; it can be extended for a fee. Handles are first come, first
 * served; a taken one gets suggestions (+ year, + city, swapped names, then a short random suffix).
 */
@Service
public class PublishService {

    private final InvitationRepository invitations;
    private final InviteAccountRepository accounts;
    private final GuestRepository guests;
    private final TemplateService templates;
    private final InvitationService invitationService;
    private final InviteHandlePolicy policy;
    private final InviteTokens tokens;
    private final InvitationProperties properties;
    private final InviteMailer mailer;
    private final Clock clock;

    public PublishService(InvitationRepository invitations, InviteAccountRepository accounts, GuestRepository guests, TemplateService templates, InvitationService invitationService,
                          InviteHandlePolicy policy, InviteTokens tokens,
                          InvitationProperties properties, InviteMailer mailer, @Qualifier("invitationClock") Clock clock) {
        this.invitations = invitations;
        this.accounts = accounts;
        this.guests = guests;
        this.templates = templates;
        this.invitationService = invitationService;
        this.policy = policy;
        this.tokens = tokens;
        this.properties = properties;
        this.mailer = mailer;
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

    /** Publish: free for a signed-up couple (plan FREE: our stamp and promotions on it), or a card
     * already paid for (the couple picked another link, or the first was taken when the payment landed). */
    @Transactional
    public InvitationView publish(UUID accountId, UUID invitationId, PublishRequest request) {
        invitationService.requireOwner(accountId, invitationId); // the couple publishes, never their helper
        Invitation inv = invitationService.requireEditable(accountId, invitationId);
        if (inv.getPlan() == null) {
            InviteAccount publisher = requireSignedUp(accountId);
            if (templates.requireLive(inv.getTemplateCode(), TemplateKind.INVITATION).getPricePaise() > 0) {
                throw InvitationException.badRequest("PAID_DESIGN", "This design is a paid design; choose a plan to publish it, or pick a free design");
            }
            if (guests.countByInvitationId(inv.getId()) > CardPlan.FREE_GUEST_LIMIT) {
                throw InvitationException.badRequest("TOO_MANY_GUESTS", "The free card holds " + CardPlan.FREE_GUEST_LIMIT
                        + " guests. Remove some, or choose card + guest management for any number");
            }
            requireReadyToPay(inv, request.handle());
            inv.setPlan(CardPlan.FREE);
            InvitationView live = publishPaid(inv.getId(), request.handle());
            tellOpsAboutFreeCard(publisher, inv);
            return live;
        }
        return publishPaid(inv.getId(), request.handle());
    }

    /** A free card is a lead: ops gets who published it (name, relation, WhatsApp) to call and offer a plan. */
    private void tellOpsAboutFreeCard(InviteAccount publisher, Invitation inv) {
        String ops = properties.getOpsEmail();
        if (ops == null || ops.isBlank()) return;
        InviteMailer.FreeCardLead lead = new InviteMailer.FreeCardLead(publisher.getName(), publisher.getRelation().name(),
                publisher.getPhone(), publisher.getEmail(), MemberService.couple(inv), invitationService.url(inv));
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            mailer.sendFreeCardLead(ops, lead);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                mailer.sendFreeCardLead(ops, lead);
            }
        });
    }

    /** A free card goes live only from a signed-up account with a phone, a name and who they are to the
     * couple: no anonymous pages, and we know who to call about their card. */
    private InviteAccount requireSignedUp(UUID accountId) {
        InviteAccount account = accounts.findById(accountId).orElseThrow(() -> InvitationException.notFound("Account"));
        if (account.isGuest() || account.getPhone() == null || account.getPhone().isBlank()) {
            throw InvitationException.badRequest("SIGN_UP_TO_PUBLISH", "Sign up with your email and WhatsApp number to publish your card for free");
        }
        if (account.getName() == null || account.getName().isBlank() || account.getRelation() == null) {
            throw InvitationException.badRequest("ABOUT_YOU", "Tell us your name and who you are to the couple to publish your card for free");
        }
        return account;
    }

    /** Called once the card's payment has landed (checkout confirm or the background check). */
    @Transactional
    public InvitationView publishPaid(UUID invitationId, String wantedHandle) {
        Invitation inv = invitations.findById(invitationId).orElseThrow(() -> InvitationException.notFound("Invitation"));
        String handle = policy.normalize(wantedHandle);
        if (inv.getStatus() == InvitationStatus.PUBLISHED) {
            if (handle.equals(inv.getHandle())) return invitationService.view(inv); // repeated click or retry
            throw InvitationException.conflict("ALREADY_PUBLISHED", "This invitation is already live at " + invitationService.url(inv));
        }
        if (inv.getPlan() == null) {
            throw InvitationException.paymentRequired("Pay for your card first; the link goes live as soon as you do");
        }
        if (!inv.getStatus().canMoveTo(InvitationStatus.PUBLISHED) || inv.getStatus() == InvitationStatus.ENDED) {
            throw InvitationException.conflict("CANNOT_PUBLISH", "This invitation can't be published; extend it instead");
        }
        requireHandleFree(inv, handle);

        OffsetDateTime now = OffsetDateTime.now(clock);
        inv.setHandle(handle);
        inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setPublishedAt(now);
        inv.setExpiresAt(liveUntil(inv.getId(), now));
        inv.setUpdatedAt(now);
        try {
            invitations.saveAndFlush(inv);
        } catch (DataIntegrityViolationException race) {
            throw InvitationException.conflict("HANDLE_TAKEN", "dalaillama.in/w/" + handle + " was just taken. Pick another.");
        }
        return invitationService.view(inv);
    }

    /** Before taking money for the card: it has what a card needs and the chosen link is free. */
    @Transactional(readOnly = true)
    public void requireReadyToPay(Invitation inv, String wantedHandle) {
        requireReady(inv);
        requireHandleFree(inv, policy.normalize(wantedHandle));
    }

    /** A paid extension (inside the payment's transaction). */
    public void extendPaid(Invitation inv) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime from = inv.getExpiresAt() == null || inv.getExpiresAt().isBefore(now) ? now : inv.getExpiresAt();
        inv.setExpiresAt(from.plusDays(properties.getExtendDays()));
        if (inv.getHandle() != null) inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setUpdatedAt(now);
        invitations.save(inv);
    }

    private void requireHandleFree(Invitation inv, String handle) {
        policy.problem(handle).ifPresent(p -> {
            throw InvitationException.badRequest("BAD_HANDLE", "That link name is not allowed (" + p.name() + ")");
        });
        if (!isFreeFor(handle, inv.getId())) {
            throw InvitationException.conflict("HANDLE_TAKEN", "dalaillama.in/w/" + handle + " is taken. Try: " + String.join(", ", suggestions(inv)));
        }
    }

    private void requireReady(Invitation inv) {
        List<String> missing = new ArrayList<>();
        if (inv.getBrideName() == null || inv.getBrideName().isBlank()) missing.add("bride's name");
        if (inv.getGroomName() == null || inv.getGroomName().isBlank()) missing.add("groom's name");
        if (invitationService.events(inv.getId()).isEmpty()) missing.add("at least one event");
        if (!missing.isEmpty()) {
            throw InvitationException.badRequest("NOT_READY", "Before publishing, add " + String.join(", ", missing));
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
