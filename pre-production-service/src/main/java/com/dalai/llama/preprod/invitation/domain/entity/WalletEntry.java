package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.WalletEntryStatus;
import com.dalai.llama.preprod.invitation.domain.WalletEntryType;

/** Append-only ledger line. Balance = sum of POSTED amounts; nothing is ever updated in place
 * except a PENDING recharge being confirmed or rejected. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_wallet_entry")
public class WalletEntry {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "account_id", nullable = false) private UUID accountId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private WalletEntryType type;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private WalletEntryStatus status;
    @Enumerated(EnumType.STRING) private ChargeAction action;
    @Column(name = "amount_paise", nullable = false) private long amountPaise;
    @Column(name = "invitation_id") private UUID invitationId;
    @Column(name = "idempotency_key", unique = true) private String idempotencyKey;
    private String reference;
    private String note;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
}
