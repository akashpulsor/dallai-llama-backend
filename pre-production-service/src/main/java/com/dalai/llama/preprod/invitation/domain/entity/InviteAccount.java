package com.dalai.llama.preprod.invitation.domain.entity;

import com.dalai.llama.preprod.invitation.domain.AccountRelation;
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
    private String phone;
    private String name;
    /** Set for a creator: their creator-app login (JWT subject). Null for couples. */
    @Column(name = "creator_user_id") private UUID creatorUserId;
    /** Set for a couple who signs in with Keycloak: their Keycloak user id. */
    @Column(name = "keycloak_user_id") private UUID keycloakUserId;
    /** Trying the studio without signing in: the email is a placeholder until they sign in
     * with their own, and their cards then move to that account. */
    @Column(nullable = false) private boolean guest;
    /** BCrypt; set when a guest registers with a password after paying. Null for code/Keycloak sign-in. */
    @Column(name = "password_hash") private String passwordHash;
    /** Who signed up: the bride, the groom, family, a friend or a planner. */
    @Enumerated(EnumType.STRING) private AccountRelation relation;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "last_login_at") private OffsetDateTime lastLoginAt;
}
