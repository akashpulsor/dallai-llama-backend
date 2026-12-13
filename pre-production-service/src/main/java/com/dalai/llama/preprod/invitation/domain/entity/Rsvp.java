package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.RsvpAnswer;

@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_rsvp")
public class Rsvp {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "guest_id", nullable = false) private UUID guestId;
    @Column(name = "event_id", nullable = false) private UUID eventId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private RsvpAnswer answer;
    @Column(nullable = false) private int headcount;
    private String food;
    private String note;
    @Column(name = "updated_at", nullable = false) private OffsetDateTime updatedAt;
}
