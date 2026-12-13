package com.dalai.llama.preprod.invitation.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.dalai.llama.preprod.invitation.domain.EventType;

@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_event")
public class InviteEvent {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(name = "invitation_id", nullable = false) private UUID invitationId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private EventType type;
    @Column(nullable = false) private String title;
    @Column(name = "starts_at", nullable = false) private OffsetDateTime startsAt;
    @Column(name = "ends_at") private OffsetDateTime endsAt;
    @Column(name = "venue_name") private String venueName;
    @Column(name = "venue_address") private String venueAddress;
    @Column(name = "map_url") private String mapUrl;
    @Column(name = "dress_code") private String dressCode;
    private String note;
    @Column(name = "sort_order", nullable = false) private int sortOrder;
}
