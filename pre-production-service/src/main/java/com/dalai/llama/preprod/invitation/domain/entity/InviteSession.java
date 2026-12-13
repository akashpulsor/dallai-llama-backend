package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A signed-in browser. The raw token goes to the client once; only its SHA-256 is kept. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_session")
public class InviteSession {
    @Id @Column(name = "token_hash") private String tokenHash;
    @Column(name = "account_id", nullable = false) private UUID accountId;
    @Column(name = "expires_at", nullable = false) private OffsetDateTime expiresAt;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
}
