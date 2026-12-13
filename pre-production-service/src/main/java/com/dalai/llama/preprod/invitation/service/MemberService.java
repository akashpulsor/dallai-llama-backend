package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.MemberRole;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InvitationMember;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationView;
import com.dalai.llama.preprod.invitation.dto.MemberDtos.AddMemberRequest;
import com.dalai.llama.preprod.invitation.dto.MemberDtos.HandoverRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationMemberRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;

/** Who may work on a card. The owner is the couple: they publish, pay (the ₹1,999 card and AI from
 * their wallet) and decide who helps. Editors are usually a creator building it for them.
 * Two ways in: the couple adds a creator, or a creator makes the card and hands it over. */
@Service
public class MemberService {

    private final InvitationService invitationService;
    private final InvitationRepository invitations;
    private final InvitationMemberRepository members;
    private final InviteAccountRepository accounts;
    private final InviteMailer mailer;
    private final Clock clock;

    public MemberService(InvitationService invitationService, InvitationRepository invitations,
                         InvitationMemberRepository members, InviteAccountRepository accounts, InviteMailer mailer,
                         @Qualifier("invitationClock") Clock clock) {
        this.invitationService = invitationService;
        this.invitations = invitations;
        this.members = members;
        this.accounts = accounts;
        this.mailer = mailer;
        this.clock = clock;
    }

    /** The couple lets someone (a creator) help build their card. */
    @Transactional
    public InvitationView add(UUID accountId, UUID invitationId, AddMemberRequest r) {
        Invitation inv = invitationService.requireOwner(accountId, invitationId);
        InviteAccount helper = findOrCreate(r.email(), r.name(), null);
        if (helper.getId().equals(inv.getAccountId())) {
            throw InvitationException.badRequest("ALREADY_OWNER", "That is your own email address");
        }
        if (!members.existsByInvitationIdAndAccountId(inv.getId(), helper.getId())) {
            addEditor(inv.getId(), helper.getId());
            mailer.sendCardAccess(helper.getEmail(), nameOf(accountId), couple(inv), false);
        }
        return invitationService.view(inv);
    }

    @Transactional
    public InvitationView remove(UUID accountId, UUID invitationId, UUID memberAccountId) {
        Invitation inv = invitationService.requireAccess(accountId, invitationId);
        boolean leaving = memberAccountId.equals(accountId);
        if (!leaving && !inv.getAccountId().equals(accountId)) {
            throw InvitationException.conflict("OWNER_ONLY", "Only the couple who owns this invitation can do that");
        }
        members.findByInvitationIdAndAccountId(inv.getId(), memberAccountId).ifPresent(members::delete);
        return invitationService.view(inv);
    }

    /** A creator made the card for a couple: the couple becomes the owner (they publish and pay) and
     * the creator stays on as an editor. Only before publishing, so nobody's paid link changes hands. */
    @Transactional
    public InvitationView handover(UUID accountId, UUID invitationId, HandoverRequest r) {
        Invitation inv = invitationService.requireOwner(accountId, invitationId);
        if (inv.getPublishedAt() != null) {
            throw InvitationException.conflict("ALREADY_PUBLISHED", "A published invitation can't be handed over");
        }
        InviteAccount couple = findOrCreate(r.email(), r.name(), r.phone());
        if (couple.getId().equals(accountId)) {
            throw InvitationException.badRequest("ALREADY_OWNER", "That is your own email address");
        }
        members.findByInvitationIdAndAccountId(inv.getId(), couple.getId()).ifPresent(members::delete);
        inv.setAccountId(couple.getId());
        inv.setUpdatedAt(OffsetDateTime.now(clock));
        invitations.save(inv);
        addEditor(inv.getId(), accountId);
        mailer.sendCardAccess(couple.getEmail(), nameOf(accountId), couple(inv), true);
        return invitationService.view(inv);
    }

    /** The couple started this card from a creator's shared design link: that creator helps build
     * it. Only a real creator account counts; anything else in the link is ignored. */
    @Transactional
    public void joinFromSharedLink(UUID coupleAccountId, UUID invitationId, UUID creatorAccountId) {
        if (creatorAccountId == null || creatorAccountId.equals(coupleAccountId)) return;
        Invitation inv = invitationService.requireOwner(coupleAccountId, invitationId);
        accounts.findById(creatorAccountId)
                .filter(a -> a.getCreatorUserId() != null)
                .ifPresent(creator -> ensureEditor(inv, creator.getId()));
    }

    /** Make someone an editor of the card unless they already own or edit it. */
    void ensureEditor(Invitation inv, UUID accountId) {
        if (!inv.getAccountId().equals(accountId) && !members.existsByInvitationIdAndAccountId(inv.getId(), accountId)) {
            addEditor(inv.getId(), accountId);
        }
    }

    private void addEditor(UUID invitationId, UUID accountId) {
        InvitationMember m = new InvitationMember();
        m.setInvitationId(invitationId);
        m.setAccountId(accountId);
        m.setRole(MemberRole.EDITOR);
        m.setCreatedAt(OffsetDateTime.now(clock));
        members.save(m);
    }

    /** The person may not have signed in yet; their account waits for them under this email. */
    private InviteAccount findOrCreate(String email, String name, String phone) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        return accounts.findByEmailIgnoreCase(normalized).orElseGet(() -> {
            InviteAccount a = new InviteAccount();
            a.setEmail(normalized);
            a.setName(name == null || name.isBlank() ? null : name.trim());
            a.setPhone(phone == null || phone.isBlank() ? null : phone.replace(" ", ""));
            a.setCreatedAt(OffsetDateTime.now(clock));
            return accounts.save(a);
        });
    }

    String nameOf(UUID accountId) {
        return accounts.findById(accountId).map(a -> a.getName() == null || a.getName().isBlank() ? a.getEmail() : a.getName())
                .orElse("Someone");
    }

    static String couple(Invitation inv) {
        String bride = inv.getBrideName() == null ? "" : inv.getBrideName();
        String groom = inv.getGroomName() == null ? "" : inv.getGroomName();
        String both = (bride + " & " + groom).trim();
        return both.equals("&") ? "your wedding" : both.replaceAll("^& | &$", "");
    }
}
