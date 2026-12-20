package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.ClipOrigin;
import com.dalai.llama.postprod.domain.ClipVersionStatus;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.domain.entity.FilmRenderStatus;
import com.dalai.llama.postprod.domain.entity.ShotClipVersion;
import com.dalai.llama.postprod.kafka.FilmAssemblyRequestedPublisher;
import com.dalai.llama.postprod.repository.FilmRenderRepository;
import com.dalai.llama.postprod.repository.ShotClipVersionRepository;
import com.dalai.llama.postprod.service.clip.finish.FilmFinish;
import com.dalai.llama.postprod.service.preproduction.PreProductionClient;
import com.dalai.llama.postprod.service.preproduction.PreProductionShotSummary;
import com.dalai.llama.postprod.service.videogen.VideoGenerationClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Versions of a film: every join is one, named to tell them apart, and the one published last is
 * what the profile plays -- so making a new version never changes what people see. */
class FilmVersionsTest {

    private final FilmRenderRepository renders = mock(FilmRenderRepository.class);
    private final ShotClipVersionRepository clips = mock(ShotClipVersionRepository.class);
    private final PreProductionClient preProduction = mock(PreProductionClient.class);
    private final UUID tenantId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private FilmAssemblyService service;

    @BeforeEach
    void setUp() {
        service = new FilmAssemblyService(renders, mock(FilmAssemblyRequestedPublisher.class), clips, preProduction,
                mock(VideoGenerationClient.class), mock(ShotClipVersionService.class), mock(FfmpegClipProcessor.class),
                mock(ClipObjectStore.class), mock(com.dalai.llama.postprod.service.sound.SoundLayerService.class),
                mock(com.dalai.llama.postprod.service.clip.finish.FilmFinishService.class),
                mock(com.dalai.llama.postprod.service.dub.DubLayers.class));
        UUID shotId = UUID.randomUUID();
        when(preProduction.listShots(tenantId, projectId)).thenReturn(List.of(new PreProductionShotSummary(shotId, "S1", 1, 4, false)));
        when(clips.findByProjectIdAndStatus(projectId, ClipVersionStatus.ACTIVE)).thenReturn(List.of(ShotClipVersion.builder()
                .versionId(UUID.randomUUID()).tenantId(tenantId).projectId(projectId).shotId(shotId).shotRef("S1")
                .versionNumber(1).origin(ClipOrigin.GENERATED).status(ClipVersionStatus.ACTIVE)
                .bucket("clips").objectKey("a.mp4").createdAt(OffsetDateTime.now()).build()));
        when(renders.save(any(FilmRender.class))).thenAnswer(invocation -> invocation.getArgument(0));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void aJoinCarriesTheNameItWasGivenTrimmedAndABlankNameIsNone() {
        assertThat(service.request(tenantId, projectId, userId, FilmFinish.PLAIN, "  Bridal ").getVersionName()).isEqualTo("Bridal");
        assertThat(service.request(tenantId, projectId, userId, FilmFinish.PLAIN, " ").getVersionName()).isNull();
        assertThat(service.request(tenantId, projectId, userId, FilmFinish.PLAIN).getVersionName()).isNull();
    }

    @Test
    void theProfilePlaysTheVersionPublishedLastNotTheNewestOne() {
        FilmRender original = FilmRender.builder().renderId(UUID.randomUUID()).projectId(projectId)
                .status(FilmRenderStatus.COMPLETED).published(true).build();
        FilmRender bridal = FilmRender.builder().renderId(UUID.randomUUID()).projectId(projectId)
                .status(FilmRenderStatus.COMPLETED).versionName("Bridal").build();
        when(renders.findTopByProjectIdAndStatusAndPublishedIsTrueAndLanguageIsNullOrderByPublishedAtDesc(projectId, FilmRenderStatus.COMPLETED))
                .thenReturn(Optional.of(original));
        when(renders.findTopByProjectIdAndStatusAndLanguageIsNullOrderByCreatedAtDesc(projectId, FilmRenderStatus.COMPLETED))
                .thenReturn(Optional.of(bridal));
        assertThat(service.latestFinished(projectId)).contains(original);

        // Nothing published yet: the newest finished version, as before.
        when(renders.findTopByProjectIdAndStatusAndPublishedIsTrueAndLanguageIsNullOrderByPublishedAtDesc(projectId, FilmRenderStatus.COMPLETED))
                .thenReturn(Optional.empty());
        assertThat(service.latestFinished(projectId)).contains(bridal);
    }

    @Test
    void aVersionCanBeRenamedOrItsNameClearedButOnlyInItsOwnProject() {
        FilmRender film = FilmRender.builder().renderId(UUID.randomUUID()).tenantId(tenantId).projectId(projectId)
                .status(FilmRenderStatus.COMPLETED).build();
        when(renders.findByRenderIdAndTenantId(film.getRenderId(), tenantId)).thenReturn(Optional.of(film));
        assertThat(service.rename(tenantId, projectId, film.getRenderId(), " Invitation ").getVersionName()).isEqualTo("Invitation");
        assertThat(service.rename(tenantId, projectId, film.getRenderId(), "").getVersionName()).isNull();
        assertThatThrownBy(() -> service.rename(tenantId, UUID.randomUUID(), film.getRenderId(), "x")).hasMessageContaining("No such version");
    }
}
