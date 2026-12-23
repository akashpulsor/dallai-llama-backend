package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardCaption;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.CardVideoStatus;
import com.dalai.llama.preprod.invitation.domain.entity.CardVideo;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.dto.CardVideoDtos.CardVideoView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.kafka.CardVideoKafka;
import com.dalai.llama.preprod.invitation.kafka.CardVideoRenderCompletedEvent;
import com.dalai.llama.preprod.invitation.kafka.CardVideoRenderRequestedEvent;
import com.dalai.llama.preprod.invitation.repository.CardVideoRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The couple's own card as a video. In the studio's video editor they see the card play itself
 * (envelope, then a slow scroll) with their captions and their card's song; editing and previewing
 * are free. The video comes with the VIDEO and VIDEO_MUSIC plans (cards paid through the earlier
 * CARD_VIDEO purpose keep theirs); then each "Make my video" asks post-production to record
 * that same page and lay the captions and song over it. The MP4 comes back to download, and can
 * be made again after more edits, up to {@code cardVideoRenders} times.
 *
 * <p>The recorded page reads the card by a short-lived token, never by id, so a draft can be
 * recorded without being public.
 */
@Slf4j
@Service
public class CardVideoService {

    private static final int VIDEO_LINK_HOURS = 24;
    private static final int MUSIC_LINK_HOURS = 2;
    /** A render nobody answered in this long can be asked for again. */
    static final int STUCK_MINUTES = 20;

    private final CardVideoRepository videos;
    private final InvitationService invitations;
    private final InvitationRepository invitationRows;
    private final MediaService media;
    private final InviteTokens tokens;
    private final InvitationProperties properties;
    private final CardVideoKafka.Publisher publisher;
    private final Clock clock;

    public CardVideoService(CardVideoRepository videos, InvitationService invitations, InvitationRepository invitationRows,
                            MediaService media, InviteTokens tokens, InvitationProperties properties,
                            CardVideoKafka.Publisher publisher, @Qualifier("invitationClock") Clock clock) {
        this.videos = videos;
        this.invitations = invitations;
        this.invitationRows = invitationRows;
        this.media = media;
        this.tokens = tokens;
        this.properties = properties;
        this.publisher = publisher;
        this.clock = clock;
    }

    /** The editor: also hands out a fresh preview link for its phone. */
    @Transactional
    public CardVideoView open(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireAccess(accountId, invitationId);
        CardVideo v = rowOf(inv.getId());
        String token = tokens.sessionToken();
        v.setPreviewTokenHash(InviteTokens.sha256(token));
        v.setTokensExpireAt(now().plusHours(properties.getCardVideoTokenHours()));
        return view(save(v), properties.getCardVideoPageUrl() + token);
    }

    @Transactional
    public CardVideoView saveCaptions(UUID accountId, UUID invitationId, List<CardCaption> captions) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        CardVideo v = rowOf(inv.getId());
        v.setCaptions(new ArrayList<>(captions));
        return view(save(v), null);
    }

    /** Paid: record it now. Idempotent while a render is in flight. */
    @Transactional
    public CardVideoView render(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        CardVideo v = rowOf(inv.getId());
        if (!paid(inv, v)) throw InvitationException.conflict("NOT_PAID", "Choose a video plan first");
        boolean stuck = v.getStatus() == CardVideoStatus.QUEUED && v.getRequestedAt() != null
                && v.getRequestedAt().isBefore(now().minusMinutes(STUCK_MINUTES));
        if (v.getStatus() == CardVideoStatus.QUEUED && !stuck) return view(v, null);
        if (stuck) v.setRenders(Math.max(0, v.getRenders() - 1)); // never answered: that try doesn't count
        if (v.getRenders() >= properties.getCardVideoRenders()) {
            throw InvitationException.conflict("NO_RENDERS_LEFT", "This video has been made " + v.getRenders() + " times, the most it can be. Download the last one.");
        }
        String token = tokens.sessionToken();
        UUID renderId = UUID.randomUUID();
        v.setRenderId(renderId);
        v.setRenderTokenHash(InviteTokens.sha256(token));
        v.setTokensExpireAt(now().plusHours(properties.getCardVideoTokenHours()));
        v.setStatus(CardVideoStatus.QUEUED);
        v.setError(null);
        v.setRequestedAt(now());
        v.setRenders(v.getRenders() + 1);
        save(v);
        String musicUrl = media.music(inv.getId()).map(m -> media.internalUrl(m, MUSIC_LINK_HOURS)).orElse(null);
        CardVideoRenderRequestedEvent event = new CardVideoRenderRequestedEvent(renderId, inv.getId(),
                properties.getCardVideoPageUrl() + token, musicUrl, List.copyOf(v.getCaptions()),
                media.bucket(), media.cardVideoKey(inv.getId(), renderId));
        afterCommit(() -> publisher.publish(event));
        log.info("invitation.card_video.requested invitation={} render={} renders={}", inv.getId(), renderId, v.getRenders());
        return view(v, null);
    }

    /** A paid CARD_VIDEO payment (from PaymentService.markPaid). */
    @Transactional
    public void markPaid(UUID invitationId, UUID paymentId) {
        CardVideo v = rowOf(invitationId);
        if (v.paid()) return;
        v.setPaymentId(paymentId);
        v.setPaidAt(now());
        save(v);
    }

    /** The card's plan includes the video, or it was bought on its own earlier. */
    private static boolean paid(Invitation inv, CardVideo v) {
        return (inv.getPlan() != null && inv.getPlan().video()) || v.paid();
    }

    /** post-production's answer. Only the render in flight counts: a redelivered or stale answer is ignored. */
    @Transactional
    public void completed(CardVideoRenderCompletedEvent e) {
        videos.findById(e.invitationId())
                .filter(v -> v.getStatus() == CardVideoStatus.QUEUED && e.renderId().equals(v.getRenderId()))
                .ifPresentOrElse(v -> {
                    if (e.ok()) {
                        v.setStatus(CardVideoStatus.DONE);
                        v.setOutputKey(media.cardVideoKey(v.getInvitationId(), v.getRenderId()));
                    } else {
                        v.setStatus(CardVideoStatus.FAILED);
                        v.setError(e.error() == null || e.error().isBlank() ? "The video couldn't be made. Try again." : e.error());
                        v.setRenders(Math.max(0, v.getRenders() - 1)); // a failed try doesn't count
                    }
                    v.setRenderTokenHash(null);
                    v.setFinishedAt(now());
                    save(v);
                    log.info("invitation.card_video.completed invitation={} render={} ok={} seconds={}", v.getInvitationId(), v.getRenderId(), e.ok(), e.seconds());
                }, () -> log.info("invitation.card_video.stale render={}", e.renderId()));
    }

    /** The card behind a preview or render link, while the link is fresh. */
    @Transactional(readOnly = true)
    public Invitation requireByToken(String token) {
        String hash = InviteTokens.sha256(token == null ? "" : token);
        return videos.findByPreviewTokenHashOrRenderTokenHash(hash, hash)
                .filter(v -> v.getTokensExpireAt() != null && v.getTokensExpireAt().isAfter(now()))
                .flatMap(v -> invitationRows.findById(v.getInvitationId()))
                .orElseThrow(() -> InvitationException.notFound("Video preview"));
    }

    // ---- helpers -------------------------------------------------------------------------------

    private CardVideo rowOf(UUID invitationId) {
        return videos.findById(invitationId).orElseGet(() -> {
            CardVideo v = new CardVideo();
            v.setInvitationId(invitationId);
            v.setCreatedAt(now());
            return v;
        });
    }

    private CardVideo save(CardVideo v) {
        v.setUpdatedAt(now());
        return videos.save(v);
    }

    private CardVideoView view(CardVideo v, String previewUrl) {
        String videoUrl = v.getStatus() == CardVideoStatus.DONE && v.getOutputKey() != null ? media.presignDownload(v.getOutputKey(), "wedding-invitation-video.mp4", VIDEO_LINK_HOURS) : null;
        Invitation inv = invitationRows.findById(v.getInvitationId()).orElseThrow();
        boolean paid = paid(inv, v);
        // Not paid: what the video plan costs this card now (the whole plan, or the step up from its plan).
        long price = paid ? 0 : inv.getPlan() == null ? properties.priceOf(CardPlan.VIDEO, clock.instant())
                : properties.upgradePrice(inv.getPlan(), CardPlan.VIDEO, clock.instant());
        return new CardVideoView(List.copyOf(v.getCaptions()), paid, price, v.getStatus(), videoUrl,
                Math.max(0, properties.getCardVideoRenders() - v.getRenders()), v.getError(), v.getFinishedAt(), previewUrl,
                media.music(v.getInvitationId()).isPresent());
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    private static void afterCommit(Runnable r) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            r.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                r.run();
            }
        });
    }
}
