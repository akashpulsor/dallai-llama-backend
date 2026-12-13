package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_guest")
public class Guest {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "invitation_id", nullable = false) private UUID invitationId;
    @Column(name = "group_id") private UUID groupId;
    @Column(nullable = false) private String name;
    private String phone;
    private String email;
    @Column(name = "party_size", nullable = false) private int partySize = 1;
    /** Goes in the guest's personal link: /w/<handle>?g=<token>. */
    @Column(nullable = false, unique = true) private String token;
    @Column(name = "sent_at") private OffsetDateTime sentAt;
    @Column(name = "opened_at") private OffsetDateTime openedAt;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
}
