package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.entity.FilmRenderStatus;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.kafka.FilmAssemblyRequestedPublisher;
import com.dalai.llama.postprod.repository.FilmRenderRepository;
import com.dalai.llama.postprod.repository.ShotClipVersionRepository;
import com.dalai.llama.postprod.service.preproduction.PreProductionClient;
import com.dalai.llama.postprod.service.videogen.VideoGenerationClient;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A version of a film put on the creator's profile on its own: only a finished, undubbed version of
 * this project, of this tenant, can be, and it is marked so the stamp sweep keeps it stamped. */
class FilmVersionOnProfileTest {

    private final FilmRenderRepository renders = mock(FilmRenderRepository.class);
    private final FilmAssemblyService service = new FilmAssemblyService(
            renders, mock(FilmAssemblyRequestedPublisher.class), mock(ShotClipVersionRepository.class), mock(PreProductionClient.class),
            mock(VideoGenerationClient.class), mock(ShotClipVersionService.class), mock(FfmpegClipProcessor.class), mock(ClipObjectStore.class),
            mock(com.dalai.llama.postprod.service.sound.SoundLayerService.class),
            mock(com.dalai.llama.postprod.service.clip.finish.FilmFinishService.class), mock(com.dalai.llama.postprod.service.dub.DubLayers.class));

    private final UUID tenantId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();

    private FilmRender render(FilmRenderStatus status, UUID project, String language) {
        FilmRender render = FilmRender.builder().renderId(UUID.randomUUID()).tenantId(tenantId).projectId(project).status(status).language(language).build();
        when(renders.findByRenderIdAndTenantId(render.getRenderId(), tenantId)).thenReturn(Optional.of(render));
        return render;
    }

    @Test
    void aFinishedVersionGoesOnTheProfileAndIsMarkedForStamping() {
        FilmRender bridal = render(FilmRenderStatus.COMPLETED, projectId, null);
        when(renders.save(any(FilmRender.class))).thenAnswer(i -> i.getArgument(0));

        assertTrue(service.markOnProfile(tenantId, projectId, bridal.getRenderId(), true).isPresent());
        assertTrue(bridal.isOnProfile());
        service.markOnProfile(tenantId, projectId, bridal.getRenderId(), false);
        assertEquals(false, bridal.isOnProfile());
    }

    @Test
    void anUnfinishedVersionADubOrAnotherProjectsFilmIsNot() {
        FilmRender joining = render(FilmRenderStatus.PROCESSING, projectId, null);
        FilmRender hindi = render(FilmRenderStatus.COMPLETED, projectId, "hi");
        FilmRender elsewhere = render(FilmRenderStatus.COMPLETED, UUID.randomUUID(), null);

        for (FilmRender render : new FilmRender[] {joining, hindi, elsewhere}) {
            assertTrue(service.finishedVersion(tenantId, projectId, render.getRenderId()).isEmpty());
            assertTrue(service.markOnProfile(tenantId, projectId, render.getRenderId(), true).isEmpty());
        }
        assertTrue(service.finishedVersion(UUID.randomUUID(), projectId, joining.getRenderId()).isEmpty());
        verify(renders, never()).save(any());
    }
}
