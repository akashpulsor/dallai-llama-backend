package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One emailed login code. Only its SHA-256 is stored. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_otp")
public class InviteOtp {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false) private String email;
    @Column(name = "code_hash", nullable = false) private String codeHash;
    @Column(nullable = false) private int attempts;
    @Column(name = "expires_at", nullable = false) private OffsetDateTime expiresAt;
    @Column(name = "consumed_at") private OffsetDateTime consumedAt;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
}
