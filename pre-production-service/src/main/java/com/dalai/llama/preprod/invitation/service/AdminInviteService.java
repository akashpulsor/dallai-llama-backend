package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationSummaryView;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.WalletEntryView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Ops actions that cut across accounts: list, take down, credit a wallet by email. */
@Slf4j
@Service
public class AdminInviteService {

    private final InvitationRepository invitations;
    private final InviteAccountRepository accounts;
    private final InvitationService invitationService;
    private final WalletService wallet;
    private final Clock clock;

    public AdminInviteService(InvitationRepository invitations, InviteAccountRepository accounts,
                              InvitationService invitationService, WalletService wallet,
                              @Qualifier("invitationClock") Clock clock) {
        this.invitations = invitations;
        this.accounts = accounts;
        this.invitationService = invitationService;
        this.wallet = wallet;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<InvitationSummaryView> recent(int limit) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return invitations.findByOrderByCreatedAtDesc(PageRequest.of(0, Math.min(Math.max(limit, 1), 200))).stream()
                .map(i -> new InvitationSummaryView(i.getId(), i.effectiveStatus(now), i.getHandle(), invitationService.url(i),
                        i.getTemplateCode(), i.getBrideName(), i.getGroomName(), i.getExpiresAt(), i.getUpdatedAt(), i.getAccountId()))
                .toList();
    }

    @Transactional
    public void takeDown(UUID invitationId, String reason) {
        Invitation inv = invitations.findById(invitationId).orElseThrow(() -> InvitationException.notFound("Invitation"));
        if (!inv.getStatus().canMoveTo(InvitationStatus.TAKEN_DOWN)) {
            throw InvitationException.conflict("ALREADY_DOWN", "Already taken down");
        }
        inv.setStatus(InvitationStatus.TAKEN_DOWN);
        inv.setUpdatedAt(OffsetDateTime.now(clock));
        invitations.save(inv);
        log.info("Invitation {} ({}) taken down: {}", inv.getId(), inv.getHandle(), reason);
    }

    @Transactional
    public WalletEntryView credit(String email, long amountPaise, String reference, String note) {
        InviteAccount account = accounts.findByEmailIgnoreCase(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> InvitationException.notFound("Account"));
        return wallet.credit(account, amountPaise, reference, note);
    }
}
