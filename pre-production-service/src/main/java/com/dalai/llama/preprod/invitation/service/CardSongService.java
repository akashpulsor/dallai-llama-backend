package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardSongStatus;
import com.dalai.llama.preprod.invitation.domain.entity.CardSong;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.dto.CardSongDtos.CardSongView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.CardSongRepository;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatRequest;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatRequest.LlmGatewayMessage;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

/**
 * A song made with AI for the card (VIDEO_MUSIC plan): the couple describes it, the music model
 * (through llm-gateway, paid by the platform's AI tenant) makes it in the background, and it
 * becomes the card's song, exactly like one they upload. Up to {@code songsPerCard} per card.
 */
@Slf4j
@Service
public class CardSongService {

    /** A song nobody finished in this long can be asked for again. */
    static final int STUCK_MINUTES = 5;

    private final CardSongRepository songs;
    private final InvitationService invitations;
    private final MediaService media;
    private final LlmGatewayClient llmGateway;
    private final InvitationProperties properties;
    private final ExecutorService executor;
    private final Clock clock;

    public CardSongService(CardSongRepository songs, InvitationService invitations, MediaService media, LlmGatewayClient llmGateway,
                           InvitationProperties properties, @Qualifier("invitationJobExecutor") ExecutorService executor,
                           @Qualifier("invitationClock") Clock clock) {
        this.songs = songs;
        this.invitations = invitations;
        this.media = media;
        this.llmGateway = llmGateway;
        this.properties = properties;
        this.executor = executor;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CardSongView get(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireAccess(accountId, invitationId);
        return view(inv, songs.findById(inv.getId()).orElseGet(() -> fresh(inv.getId())));
    }

    /** Start a song. Idempotent while one is being made. */
    @Transactional
    public CardSongView make(UUID accountId, UUID invitationId, String prompt) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        if (!included(inv)) throw InvitationException.paymentRequired("AI songs come with the card video + AI song plan");
        if (properties.getAiTenantId() == null) throw InvitationException.upstream("AI songs are not switched on yet. Upload your own song for now.");
        CardSong s = songs.findById(inv.getId()).orElseGet(() -> fresh(inv.getId()));
        boolean stuck = s.getStatus() == CardSongStatus.MAKING && s.getRequestedAt() != null
                && s.getRequestedAt().isBefore(now().minusMinutes(STUCK_MINUTES));
        if (s.getStatus() == CardSongStatus.MAKING && !stuck) return view(inv, s);
        if (stuck) s.setSongsMade(Math.max(0, s.getSongsMade() - 1)); // never finished: that try doesn't count
        if (s.getSongsMade() >= properties.getSongsPerCard()) {
            throw InvitationException.conflict("NO_SONGS_LEFT", "You've made " + s.getSongsMade() + " songs, the most for one card. Keep the one you like, or upload your own.");
        }
        s.setStatus(CardSongStatus.MAKING);
        s.setPrompt(prompt.trim());
        s.setError(null);
        s.setRequestedAt(now());
        s.setSongsMade(s.getSongsMade() + 1);
        save(s);
        UUID id = inv.getId();
        int attempt = s.getSongsMade();
        String text = prompt.trim();
        afterCommit(() -> executor.submit(() -> run(id, attempt, text)));
        log.info("invitation.song.requested invitation={} attempt={}", id, attempt);
        return view(inv, s);
    }

    /** On the studio pool: ask the music model, keep the song as the card's music. */
    void run(UUID invitationId, int attempt, String prompt) {
        try {
            LlmGatewayChatResponse response = llmGateway.chat(properties.getAiTenantId().toString(), "invite-song-" + invitationId + "-" + attempt,
                    new LlmGatewayChatRequest(properties.getMusicModel(),
                            List.of(new LlmGatewayMessage("user", prompt + ". Instrumental music for an Indian wedding invitation, no vocals.")),
                            Map.of("duration_seconds", properties.getSongSeconds()), null, null));
            String audio = response == null ? null : response.response();
            if (audio == null || audio.isBlank()) throw new IllegalStateException("The music model returned no song");
            if (audio.startsWith("data:")) {
                String type = audio.substring(5, audio.indexOf(';'));
                media.storeMusic(invitationId, Base64.getDecoder().decode(audio.substring(audio.indexOf(',') + 1)), type);
            } else {
                media.importMusic(invitationId, audio);
            }
            finish(invitationId, CardSongStatus.DONE, null);
            log.info("invitation.song.done invitation={} attempt={}", invitationId, attempt);
        } catch (Exception ex) {
            log.warn("invitation.song.failed invitation={} attempt={}", invitationId, attempt, ex);
            finish(invitationId, CardSongStatus.FAILED, "We couldn't make the song. Try again, or describe it differently.");
        }
    }

    private void finish(UUID invitationId, CardSongStatus status, String error) {
        songs.findById(invitationId).ifPresent(s -> {
            s.setStatus(status);
            s.setError(error);
            if (status == CardSongStatus.FAILED) s.setSongsMade(Math.max(0, s.getSongsMade() - 1)); // a failed try doesn't count
            save(s);
        });
    }

    private static boolean included(Invitation inv) {
        return inv.getPlan() != null && inv.getPlan().aiMusic();
    }

    private CardSongView view(Invitation inv, CardSong s) {
        return new CardSongView(included(inv), s.getStatus(), s.getPrompt(),
                Math.max(0, properties.getSongsPerCard() - s.getSongsMade()), s.getError());
    }

    private CardSong fresh(UUID invitationId) {
        CardSong s = new CardSong();
        s.setInvitationId(invitationId);
        s.setCreatedAt(now());
        return s;
    }

    private void save(CardSong s) {
        s.setUpdatedAt(now());
        songs.save(s);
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
