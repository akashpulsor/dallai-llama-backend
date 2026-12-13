package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import java.util.HashSet;
import java.util.Set;

/** "Family", "College friends", "Office" ... Each group is tagged with the events it is invited to. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_guest_group")
public class GuestGroup {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "invitation_id", nullable = false) private UUID invitationId;
    @Column(nullable = false) private String name;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "inv_guest_group_event", joinColumns = @JoinColumn(name = "group_id"))
    @Column(name = "event_id")
    private Set<UUID> eventIds = new HashSet<>();
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
}
