package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardCaption;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.CardVideoStatus;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.entity.CardVideo;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.dto.CardVideoDtos.CardVideoView;
import com.dalai.llama.preprod.invitation.kafka.CardVideoKafka;
import com.dalai.llama.preprod.invitation.kafka.CardVideoRenderCompletedEvent;
import com.dalai.llama.preprod.invitation.kafka.CardVideoRenderRequestedEvent;
import com.dalai.llama.preprod.invitation.repository.CardVideoRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The card as a video: free to edit and preview; it comes with the video plans (₹1,999 with their own
 * song), or a step up to one from a lower plan; made again after edits up to a
 * limit; only the render in flight is accepted back from post-production. */
class CardVideoServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private final MockedService<CardVideoService> mocked = MockedService.of(CardVideoService.class,
            new InvitationProperties(), new InviteTokens(), Clock.fixed(NOW, ZoneOffset.UTC));
    private final CardVideoService service = mocked.instance();
    private final CardVideoRepository rows = mocked.dependency(CardVideoRepository.class);
    private final CardVideoKafka.Publisher publisher = mocked.dependency(CardVideoKafka.Publisher.class);
    private final MediaService media = mocked.dependency(MediaService.class);
    private final UUID couple = UUID.randomUUID();
    private Invitation inv;
    private CardVideo row;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(couple);
        inv.setStatus(InvitationStatus.DRAFT);
        when(mocked.dependency(InvitationService.class).requireAccess(couple, inv.getId())).thenReturn(inv);
        when(mocked.dependency(InvitationService.class).requireEditable(couple, inv.getId())).thenReturn(inv);
        when(mocked.dependency(InvitationRepository.class).findById(inv.getId())).thenReturn(Optional.of(inv));
        row = new CardVideo();
        row.setInvitationId(inv.getId());
        row.setCreatedAt(OffsetDateTime.now(Clock.fixed(NOW, ZoneOffset.UTC)));
        when(rows.findById(inv.getId())).thenReturn(Optional.of(row));
        when(rows.save(any())).thenAnswer(a -> a.getArgument(0));
        when(media.cardVideoKey(any(), any())).thenAnswer(a -> "invitation-media/" + a.getArgument(0) + "/card-video/" + a.getArgument(1) + ".mp4");
        when(media.bucket()).thenReturn("creator-assets");
        when(media.music(any())).thenReturn(Optional.empty());
    }

    private void paid() {
        row.setPaidAt(OffsetDateTime.now(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    void openingTheEditorGivesAPreviewOfTheCardThatOnlyItsLinkOpens() {
        CardVideoView view = service.open(couple, inv.getId());

        assertThat(view.paid()).isFalse();
        assertThat(view.pricePaise()).isEqualTo(199_900L); // the video plan: the card isn't on a plan yet
        assertThat(view.previewUrl()).startsWith("https://dalaillama.in/w/_render?t=");
        String token = view.previewUrl().substring(view.previewUrl().indexOf("t=") + 2);
        assertThat(row.getPreviewTokenHash()).isEqualTo(InviteTokens.sha256(token)).isNotEqualTo(token);

        when(rows.findByPreviewTokenHashOrRenderTokenHash(row.getPreviewTokenHash(), row.getPreviewTokenHash())).thenReturn(Optional.of(row));
        assertThat(service.requireByToken(token)).isSameAs(inv);
    }

    @Test
    void anExpiredPreviewLinkOpensNothing() {
        String url = service.open(couple, inv.getId()).previewUrl();
        String token = url.substring(url.indexOf("t=") + 2);
        row.setTokensExpireAt(OffsetDateTime.now(Clock.fixed(NOW, ZoneOffset.UTC)).minusMinutes(1));
        when(rows.findByPreviewTokenHashOrRenderTokenHash(any(), any())).thenReturn(Optional.of(row));

        assertThatThrownBy(() -> service.requireByToken(token)).hasMessageContaining("not found");
    }

    @Test
    void captionsAreSavedWithoutPaying() {
        service.saveCaptions(couple, inv.getId(), List.of(new CardCaption("Ananya weds Kabir", 0, 3)));
        assertThat(row.getCaptions()).extracting(CardCaption::text).containsExactly("Ananya weds Kabir");
    }

    @Test
    void anyoneCanMakeItTwiceAndWatchItButOnlyAVideoPlanDownloadsIt() {
        inv.setPlan(CardPlan.GUESTS);
        assertThat(service.render(couple, inv.getId(), null).rendersLeft()).isEqualTo(1);
        service.completed(new CardVideoRenderCompletedEvent(row.getRenderId(), inv.getId(), true, null, 20));
        when(media.presignWatch(anyString(), anyInt())).thenReturn("https://watch");
        CardVideoView made = service.open(couple, inv.getId());
        assertThat(made.videoUrl()).isEqualTo("https://watch");
        assertThat(made.downloadUrl()).isNull();
        assertThat(made.paid()).isFalse();

        service.render(couple, inv.getId(), null);
        service.completed(new CardVideoRenderCompletedEvent(row.getRenderId(), inv.getId(), true, null, 20));
        assertThatThrownBy(() -> service.render(couple, inv.getId(), null)).hasMessageContaining("video plan");
        verify(publisher, times(2)).publish(any());

        inv.setPlan(CardPlan.VIDEO);
        when(media.presignDownload(anyString(), anyString(), anyInt())).thenReturn("https://download");
        CardVideoView paid = service.open(couple, inv.getId());
        assertThat(paid.downloadUrl()).isEqualTo("https://download");
        assertThat(paid.rendersLeft()).isEqualTo(3); // five in all once paid
    }

    @Test
    void aCardOnAPlanBelowTheVideoSeesTheStepUpAndAVideoPlanMakesItWithoutPayingAgain() {
        inv.setPlan(CardPlan.FREE);
        assertThat(service.open(couple, inv.getId()).pricePaise()).isEqualTo(199_900L);
        inv.setPlan(CardPlan.GUESTS);
        assertThat(service.open(couple, inv.getId()).pricePaise()).isEqualTo(50_000L);

        inv.setPlan(CardPlan.VIDEO_MUSIC);
        CardVideoView view = service.render(couple, inv.getId(), null);
        assertThat(view.paid()).isTrue();
        assertThat(view.pricePaise()).isZero();
        verify(publisher).publish(any());
    }

    @Test
    void aPaidVideoIsSentToPostProductionWithItsCaptionsAndWhereToWriteIt() {
        paid();
        row.setCaptions(List.of(new CardCaption("Save the date", 1, 3)));

        CardVideoView view = service.render(couple, inv.getId(), null);

        ArgumentCaptor<CardVideoRenderRequestedEvent> sent = ArgumentCaptor.forClass(CardVideoRenderRequestedEvent.class);
        verify(publisher).publish(sent.capture());
        assertThat(view.status()).isEqualTo(CardVideoStatus.QUEUED);
        assertThat(sent.getValue().renderId()).isEqualTo(row.getRenderId());
        assertThat(sent.getValue().pageUrl()).startsWith("https://dalaillama.in/w/_render?t=");
        assertThat(sent.getValue().objectKey()).endsWith("/card-video/" + row.getRenderId() + ".mp4");
        assertThat(sent.getValue().captions()).extracting(CardCaption::text).containsExactly("Save the date");
        assertThat(row.getRenders()).isEqualTo(1);
    }

    @Test
    void askingAgainWhileItIsBeingMadeSendsNothingNew() {
        paid();
        service.render(couple, inv.getId(), null);
        UUID first = row.getRenderId();
        service.render(couple, inv.getId(), null);
        assertThat(row.getRenderId()).isEqualTo(first);
        assertThat(row.getRenders()).isEqualTo(1);
    }

    @Test
    void theFinishedVideoIsReadyAndAStaleAnswerIsIgnored() {
        paid();
        service.render(couple, inv.getId(), null);
        UUID current = row.getRenderId();

        service.completed(new CardVideoRenderCompletedEvent(UUID.randomUUID(), inv.getId(), false, "old", 1));
        assertThat(row.getStatus()).isEqualTo(CardVideoStatus.QUEUED);

        service.completed(new CardVideoRenderCompletedEvent(current, inv.getId(), true, null, 38.5));
        assertThat(row.getStatus()).isEqualTo(CardVideoStatus.DONE);
        assertThat(row.getOutputKey()).endsWith(current + ".mp4");
        assertThat(row.getRenderTokenHash()).isNull();
    }

    @Test
    void aGuestGivesAnEmailAndHearsWhenTheVideoIsReady() {
        when(mocked.dependency(com.dalai.llama.preprod.invitation.repository.InviteAccountRepository.class).findById(couple))
                .thenReturn(Optional.empty());
        CardVideoView queued = service.render(couple, inv.getId(), " riya@example.com ");
        assertThat(queued.notifyEmail()).isEqualTo("riya@example.com");
        assertThat(queued.waitSeconds()).isPositive();

        service.completed(new CardVideoRenderCompletedEvent(row.getRenderId(), inv.getId(), true, null, 30));
        verify(mocked.dependency(InviteMailer.class)).sendCardVideoReady(org.mockito.ArgumentMatchers.eq("riya@example.com"), any(), org.mockito.ArgumentMatchers.eq(false));
    }

    @Test
    void aFailedRenderDoesNotUseUpATry() {
        paid();
        service.render(couple, inv.getId(), null);
        service.completed(new CardVideoRenderCompletedEvent(row.getRenderId(), inv.getId(), false, "The card didn't load.", 0));

        assertThat(row.getStatus()).isEqualTo(CardVideoStatus.FAILED);
        assertThat(row.getError()).isEqualTo("The card didn't load.");
        assertThat(row.getRenders()).isZero();
    }

    @Test
    void itCanBeMadeFiveTimesThenOnlyDownloaded() {
        paid();
        row.setRenders(5);
        assertThatThrownBy(() -> service.render(couple, inv.getId(), null)).hasMessageContaining("the most it can be");
    }

    @Test
    void aRenderNobodyAnsweredCanBeAskedForAgain() {
        paid();
        service.render(couple, inv.getId(), null);
        UUID first = row.getRenderId();
        row.setRequestedAt(row.getRequestedAt().minusMinutes(CardVideoService.STUCK_MINUTES + 1));

        service.render(couple, inv.getId(), null);

        assertThat(row.getRenderId()).isNotEqualTo(first);
        assertThat(row.getRenders()).isEqualTo(1);
    }
}
