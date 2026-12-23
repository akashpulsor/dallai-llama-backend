package com.dalai.llama.preprod.invitation.domain.entity;

import com.dalai.llama.preprod.invitation.domain.CardCaption;
import com.dalai.llama.preprod.invitation.domain.CardVideoStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One per invitation: the couple's card as a video (see V93). */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_card_video")
public class CardVideo {
    @Id @Column(name = "invitation_id") private UUID invitationId;
    @Convert(converter = CaptionListConverter.class) @Column(nullable = false) private List<CardCaption> captions = new ArrayList<>();
    @Column(name = "payment_id") private UUID paymentId;
    @Column(name = "paid_at") private OffsetDateTime paidAt;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private CardVideoStatus status = CardVideoStatus.DRAFT;
    @Column(name = "render_id") private UUID renderId;
    @Column(name = "preview_token_hash") private String previewTokenHash;
    @Column(name = "render_token_hash") private String renderTokenHash;
    @Column(name = "tokens_expire_at") private OffsetDateTime tokensExpireAt;
    @Column(name = "output_key") private String outputKey;
    @Column(nullable = false) private int renders;
    private String error;
    @Column(name = "requested_at") private OffsetDateTime requestedAt;
    /** Mailed when the video is ready (see CardVideoService.render). */
    @Column(name = "notify_email") private String notifyEmail;
    @Column(name = "finished_at") private OffsetDateTime finishedAt;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false) private OffsetDateTime updatedAt;

    public boolean paid() {
        return paidAt != null;
    }
}
