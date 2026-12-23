package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.CardSongStatus;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.entity.CardSong;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.dto.CardSongDtos.CardSongView;
import com.dalai.llama.preprod.invitation.repository.CardSongRepository;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayClient;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** An AI song comes with the card video + AI song plan only; it becomes the card's song; a failed
 * try doesn't count against the five a card can have. */
class CardSongServiceTest {

    private final InvitationProperties properties = new InvitationProperties();
    private final MockedService<CardSongService> mocked;
    private final CardSongService service;
    private final CardSongRepository songs;
    private final UUID couple = UUID.randomUUID();
    private Invitation inv;
    private CardSong row;

    CardSongServiceTest() {
        properties.setAiTenantId(UUID.randomUUID());
        mocked = MockedService.of(CardSongService.class, properties, Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC));
        service = mocked.instance();
        songs = mocked.dependency(CardSongRepository.class);
    }

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(couple);
        inv.setStatus(InvitationStatus.DRAFT);
        inv.setPlan(CardPlan.VIDEO_MUSIC);
        when(mocked.dependency(InvitationService.class).requireEditable(couple, inv.getId())).thenReturn(inv);
        when(mocked.dependency(InvitationService.class).requireAccess(couple, inv.getId())).thenReturn(inv);
        row = new CardSong();
        row.setInvitationId(inv.getId());
        when(songs.findById(inv.getId())).thenAnswer(a -> Optional.of(row));
        when(songs.save(any())).thenAnswer(a -> a.getArgument(0));
    }

    private static LlmGatewayChatResponse answer(String audio) {
        return new LlmGatewayChatResponse(UUID.randomUUID(), "elevenlabs/music-v1", audio, null, 0, "stop");
    }

    @Test
    void onlyTheAiSongPlanMakesSongs() {
        for (CardPlan plan : new CardPlan[]{null, CardPlan.FREE, CardPlan.GUESTS, CardPlan.VIDEO}) {
            inv.setPlan(plan);
            assertThat(service.get(couple, inv.getId()).included()).isFalse();
            assertThatThrownBy(() -> service.make(couple, inv.getId(), "Soft shehnai")).hasMessageContaining("AI song plan");
        }
        verify(mocked.dependency(LlmGatewayClient.class), never()).chat(anyString(), anyString(), any());
    }

    @Test
    void aSongIsAskedForInTheBackgroundAndCountsOnce() {
        CardSongView view = service.make(couple, inv.getId(), "Soft shehnai and sitar");
        assertThat(view.status()).isEqualTo(CardSongStatus.MAKING);
        assertThat(view.songsLeft()).isEqualTo(4);

        service.make(couple, inv.getId(), "Soft shehnai and sitar"); // a second tap while it's being made
        assertThat(row.getSongsMade()).isEqualTo(1);
    }

    @Test
    void aSongBackAsDataBecomesTheCardsSong() {
        byte[] mp3 = {1, 2, 3};
        LlmGatewayChatResponse response = answer("data:audio/mpeg;base64," + Base64.getEncoder().encodeToString(mp3));
        when(mocked.dependency(LlmGatewayClient.class).chat(anyString(), anyString(), any())).thenReturn(response);
        row.setStatus(CardSongStatus.MAKING);
        row.setSongsMade(1);

        service.run(inv.getId(), 1, "Soft shehnai");

        ArgumentCaptor<byte[]> bytes = ArgumentCaptor.forClass(byte[].class);
        verify(mocked.dependency(MediaService.class)).storeMusic(eq(inv.getId()), bytes.capture(), eq("audio/mpeg"));
        assertThat(bytes.getValue()).containsExactly(1, 2, 3);
        assertThat(row.getStatus()).isEqualTo(CardSongStatus.DONE);
    }

    @Test
    void aHostedSongIsCopiedOnToTheCard() {
        LlmGatewayChatResponse response = answer("https://v3.fal.media/files/song.mp3");
        when(mocked.dependency(LlmGatewayClient.class).chat(anyString(), anyString(), any())).thenReturn(response);

        service.run(inv.getId(), 1, "Festive dhol");

        verify(mocked.dependency(MediaService.class)).importMusic(inv.getId(), "https://v3.fal.media/files/song.mp3");
    }

    @Test
    void aFailedSongDoesNotCount() {
        when(mocked.dependency(LlmGatewayClient.class).chat(anyString(), anyString(), any())).thenThrow(new IllegalStateException("down"));
        row.setStatus(CardSongStatus.MAKING);
        row.setSongsMade(3);

        service.run(inv.getId(), 3, "Calm flute");

        assertThat(row.getStatus()).isEqualTo(CardSongStatus.FAILED);
        assertThat(row.getSongsMade()).isEqualTo(2);
        assertThat(row.getError()).contains("couldn't make the song");
    }

    @Test
    void fiveSongsIsTheMost() {
        row.setSongsMade(5);
        assertThatThrownBy(() -> service.make(couple, inv.getId(), "Soft shehnai")).hasMessageContaining("most for one card");
    }
}
