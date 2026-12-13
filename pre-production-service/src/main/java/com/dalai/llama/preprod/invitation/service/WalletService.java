package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.WalletEntryStatus;
import com.dalai.llama.preprod.invitation.domain.WalletEntryType;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.WalletEntry;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.RechargeRequest;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.WalletEntryView;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.WalletView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.WalletEntryRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The couple's rupee wallet, kept as an append-only ledger. Recharges arrive by UPI and wait for
 * ops to confirm them (no payment gateway is wired for couples yet); every charge is idempotent
 * on a client-supplied key and runs inside the caller's transaction, so a failed publish never
 * keeps the money.
 */
@Service
public class WalletService {

    private final WalletEntryRepository entries;
    private final InviteAccountRepository accounts;
    private final InvitationProperties properties;
    private final Clock clock;

    public WalletService(WalletEntryRepository entries, InviteAccountRepository accounts,
                         InvitationProperties properties, @Qualifier("invitationClock") Clock clock) {
        this.entries = entries;
        this.accounts = accounts;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public long balancePaise(UUID accountId) {
        return entries.balancePaise(accountId);
    }

    @Transactional(readOnly = true)
    public WalletView view(UUID accountId) {
        List<WalletEntryView> lines = entries.findByAccountIdOrderByCreatedAtDesc(accountId).stream().map(WalletService::view).toList();
        return new WalletView(balancePaise(accountId), properties.getUpiId(), properties.getPricing(), lines);
    }

    @Transactional
    public WalletEntryView requestRecharge(UUID accountId, RechargeRequest request) {
        WalletEntry entry = newEntry(accountId, WalletEntryType.RECHARGE, WalletEntryStatus.PENDING, request.amountPaise());
        entry.setReference(request.upiReference().trim());
        entry.setNote("UPI payment reported by the couple; waiting for confirmation");
        return view(entries.save(entry));
    }

    /**
     * Takes {@code amountPaise} for {@code action}. Repeating the same {@code clientKey} returns the
     * first charge instead of charging again. Zero-price actions record nothing and return empty.
     */
    @Transactional
    public Optional<WalletEntry> charge(UUID accountId, ChargeAction action, long amountPaise, UUID invitationId,
                                        String clientKey, String note) {
        String key = accountId + ":" + clientKey;
        Optional<WalletEntry> earlier = entries.findByIdempotencyKey(key);
        if (earlier.isPresent()) return earlier;
        if (amountPaise <= 0) return Optional.empty();

        accounts.lockById(accountId).orElseThrow(() -> InvitationException.notFound("Account"));
        long balance = entries.balancePaise(accountId);
        if (balance < amountPaise) {
            throw InvitationException.paymentRequired("This needs %s; your wallet has %s. Recharge to continue."
                    .formatted(rupees(amountPaise), rupees(balance)));
        }
        WalletEntry entry = newEntry(accountId, WalletEntryType.CHARGE, WalletEntryStatus.POSTED, -amountPaise);
        entry.setAction(action);
        entry.setInvitationId(invitationId);
        entry.setIdempotencyKey(key);
        entry.setNote(note);
        return Optional.of(entries.save(entry));
    }

    /** Gives a charge back (failed AI job, rejected video). Safe to call twice. */
    @Transactional
    public void refund(UUID chargeId, String note) {
        WalletEntry charge = entries.findById(chargeId).orElseThrow(() -> InvitationException.notFound("Charge"));
        String key = "refund:" + chargeId;
        if (entries.findByIdempotencyKey(key).isPresent()) return;
        WalletEntry refund = newEntry(charge.getAccountId(), WalletEntryType.REFUND, WalletEntryStatus.POSTED, -charge.getAmountPaise());
        refund.setAction(charge.getAction());
        refund.setInvitationId(charge.getInvitationId());
        refund.setIdempotencyKey(key);
        refund.setNote(note);
        entries.save(refund);
    }

    @Transactional(readOnly = true)
    public List<WalletEntryView> pendingRecharges() {
        return entries.findByStatusOrderByCreatedAtAsc(WalletEntryStatus.PENDING).stream().map(WalletService::view).toList();
    }

    @Transactional
    public WalletEntryView decideRecharge(UUID entryId, boolean approve, String note) {
        WalletEntry entry = entries.findById(entryId).orElseThrow(() -> InvitationException.notFound("Recharge"));
        if (entry.getType() != WalletEntryType.RECHARGE || entry.getStatus() != WalletEntryStatus.PENDING) {
            throw InvitationException.conflict("NOT_PENDING", "This recharge is already decided");
        }
        entry.setStatus(approve ? WalletEntryStatus.POSTED : WalletEntryStatus.REJECTED);
        if (note != null) entry.setNote(note);
        return view(entries.save(entry));
    }

    @Transactional
    public WalletEntryView credit(InviteAccount account, long amountPaise, String reference, String note) {
        WalletEntry entry = newEntry(account.getId(), WalletEntryType.RECHARGE, WalletEntryStatus.POSTED, amountPaise);
        entry.setReference(reference);
        entry.setNote(note == null ? "Credited by ops" : note);
        return view(entries.save(entry));
    }

    public static String rupees(long paise) {
        return paise % 100 == 0 ? "Rs " + (paise / 100) : "Rs %.2f".formatted(paise / 100.0);
    }

    private WalletEntry newEntry(UUID accountId, WalletEntryType type, WalletEntryStatus status, long amountPaise) {
        WalletEntry e = new WalletEntry();
        e.setAccountId(accountId);
        e.setType(type);
        e.setStatus(status);
        e.setAmountPaise(amountPaise);
        e.setCreatedAt(OffsetDateTime.now(clock));
        return e;
    }

    static WalletEntryView view(WalletEntry e) {
        return new WalletEntryView(e.getId(), e.getType(), e.getStatus(), e.getAction(), e.getAmountPaise(),
                e.getInvitationId(), e.getReference(), e.getNote(), e.getCreatedAt());
    }
}
