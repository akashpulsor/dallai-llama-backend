package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.CreatorRequestStatus;
import com.dalai.llama.preprod.invitation.domain.entity.CreatorRequest;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.dto.CreatorRequestDtos.AskCreatorRequest;
import com.dalai.llama.preprod.invitation.dto.CreatorRequestDtos.CreatorRequestView;
import com.dalai.llama.preprod.invitation.dto.CreatorRequestDtos.OpenRequestView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.CreatorRequestRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** "Ask a creator": the couple's last option when they'd rather not build the card themselves.
 * Any creator (an account signed in from the creator app) can take an open request; the first
 * one wins and becomes an editor. The couple still owns, pays and publishes. */
@Slf4j
@Service
public class CreatorRequestService {

    private final CreatorRequestRepository requests;
    private final InvitationService invitationService;
    private final InvitationRepository invitations;
    private final InviteAccountRepository accounts;
    private final MemberService members;
    private final InviteMailer mailer;
    private final Clock clock;

    public CreatorRequestService(CreatorRequestRepository requests, InvitationService invitationService,
                                 InvitationRepository invitations, InviteAccountRepository accounts, MemberService members,
                                 InviteMailer mailer, @Qualifier("invitationClock") Clock clock) {
        this.requests = requests;
        this.invitationService = invitationService;
        this.invitations = invitations;
        this.accounts = accounts;
        this.members = members;
        this.mailer = mailer;
        this.clock = clock;
    }

    // ---- the couple ------------------------------------------------------------------------------

    /** One open request per card; asking again updates the note. */
    @Transactional
    public CreatorRequestView ask(UUID accountId, UUID invitationId, AskCreatorRequest r) {
        Invitation inv = invitationService.requireOwner(accountId, invitationId);
        CreatorRequest request = requests.findByInvitationIdAndStatus(inv.getId(), CreatorRequestStatus.OPEN).orElseGet(() -> {
            CreatorRequest created = new CreatorRequest();
            created.setInvitationId(inv.getId());
            created.setStatus(CreatorRequestStatus.OPEN);
            created.setCreatedAt(OffsetDateTime.now(clock));
            return created;
        });
        request.setNote(r.note() == null || r.note().isBlank() ? null : r.note().trim());
        CreatorRequest saved = requests.save(request);
        log.info("invitation.creator_request.open invitation={} request={}", inv.getId(), saved.getId());
        return view(saved);
    }

    @Transactional(readOnly = true)
    public Optional<CreatorRequestView> latest(UUID accountId, UUID invitationId) {
        Invitation inv = invitationService.requireAccess(accountId, invitationId);
        return requests.findFirstByInvitationIdOrderByCreatedAtDesc(inv.getId()).map(this::view);
    }

    @Transactional
    public void cancel(UUID accountId, UUID invitationId) {
        Invitation inv = invitationService.requireOwner(accountId, invitationId);
        requests.findByInvitationIdAndStatus(inv.getId(), CreatorRequestStatus.OPEN).ifPresent(r -> {
            r.setStatus(CreatorRequestStatus.CANCELLED);
            requests.save(r);
        });
    }

    // ---- creators --------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<OpenRequestView> open(UUID accountId) {
        requireCreator(accountId);
        List<CreatorRequest> open = requests.findByStatusOrderByCreatedAtAsc(CreatorRequestStatus.OPEN);
        Map<UUID, Invitation> byId = invitations.findAllById(open.stream().map(CreatorRequest::getInvitationId).toList())
                .stream().collect(Collectors.toMap(Invitation::getId, Function.identity()));
        return open.stream().filter(r -> byId.containsKey(r.getInvitationId())).map(r -> {
            Invitation inv = byId.get(r.getInvitationId());
            OffsetDateTime first = invitationService.events(inv.getId()).stream().map(InviteEvent::getStartsAt)
                    .min(Comparator.naturalOrder()).orElse(null);
            return new OpenRequestView(r.getId(), inv.getId(), inv.getBrideName(), inv.getGroomName(), inv.getWeddingCity(),
                    first, inv.getTemplateCode(), r.getNote(), r.getCreatedAt());
        }).toList();
    }

    @Transactional
    public CreatorRequestView take(UUID accountId, UUID requestId) {
        InviteAccount creator = requireCreator(accountId);
        CreatorRequest request = requests.findById(requestId).orElseThrow(() -> InvitationException.notFound("Request"));
        if (requests.take(requestId, accountId, OffsetDateTime.now(clock)) == 0) {
            throw InvitationException.conflict("ALREADY_TAKEN", "Another creator took this one just now");
        }
        Invitation inv = invitations.findById(request.getInvitationId()).orElseThrow(() -> InvitationException.notFound("Invitation"));
        members.ensureEditor(inv, accountId);
        accounts.findById(inv.getAccountId()).filter(couple -> !couple.isGuest()).ifPresent(couple ->
                mailer.sendCreatorAssigned(couple.getEmail(), members.nameOf(creator.getId()), MemberService.couple(inv)));
        log.info("invitation.creator_request.taken request={} creator={}", requestId, accountId);
        return requests.findById(requestId).map(this::view).orElseThrow();
    }

    private InviteAccount requireCreator(UUID accountId) {
        return accounts.findById(accountId).filter(a -> a.getCreatorUserId() != null)
                .orElseThrow(() -> InvitationException.conflict("CREATORS_ONLY", "Only creators signed in from the creator app can see requests"));
    }

    private CreatorRequestView view(CreatorRequest r) {
        String takenBy = r.getTakenByAccountId() == null ? null : members.nameOf(r.getTakenByAccountId());
        return new CreatorRequestView(r.getId(), r.getInvitationId(), r.getStatus().name(), r.getNote(), takenBy,
                r.getCreatedAt(), r.getTakenAt());
    }
}
