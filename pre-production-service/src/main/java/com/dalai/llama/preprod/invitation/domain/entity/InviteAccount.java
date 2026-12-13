package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A couple (or their family member) using the self-serve studio. Not a platform tenant. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_account")
public class InviteAccount {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false, unique = true) private String email;
    @Column(nullable = false) private String phone;
    private String name;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "last_login_at") private OffsetDateTime lastLoginAt;
}
