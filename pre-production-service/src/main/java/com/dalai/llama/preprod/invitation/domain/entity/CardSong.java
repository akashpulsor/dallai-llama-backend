package com.dalai.llama.preprod.invitation.domain.entity;

import com.dalai.llama.preprod.invitation.domain.CardSongStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** The card's AI song requests (VIDEO_MUSIC plan). The song lands as the card's MUSIC media. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_card_song")
public class CardSong {
    @Id @Column(name = "invitation_id") private UUID invitationId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private CardSongStatus status = CardSongStatus.IDLE;
    private String prompt;
    @Column(name = "songs_made", nullable = false) private int songsMade;
    private String error;
    @Column(name = "requested_at") private OffsetDateTime requestedAt;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false) private OffsetDateTime updatedAt;
}
