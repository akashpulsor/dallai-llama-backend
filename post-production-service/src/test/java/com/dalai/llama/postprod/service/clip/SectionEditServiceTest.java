package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.entity.FilmRenderStatus;
import com.dalai.llama.postprod.domain.entity.SectionEdit;
import com.dalai.llama.postprod.kafka.SectionEditRequestedPublisher;
import com.dalai.llama.postprod.repository.SectionEditRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Editing a selected section with Kling O3 Pro: what Kling accepts (3-15 s, short side >= 720 px,
 * at most 4 reference images), and the queued job enlarging a small section, sending it with its
 * reference images and storing the result. ffmpeg is real; Kling, storage and the database are not.
 */
class SectionEditServiceTest {

    @TempDir
    Path dir;

    private final MockMultipartFile section = new MockMultipartFile("file", "s.mp4", "video/mp4", new byte[]{1, 2, 3});

    @Test
    void aSmallVerticalSectionIsEnlargedToKlingsMinimumAndOneBigEnoughIsLeftAlone() {
        assertThat(SectionEditService.sizeForKling(480, 854)).containsExactly(720, 1282);
        assertThat(SectionEditService.sizeForKling(854, 480)).containsExactly(1282, 720);
        assertThat(SectionEditService.sizeForKling(720, 1280)).isNull();
        assertThatThrownBy(() -> SectionEditService.sizeForKling(null, 1280)).hasMessageContaining("size is unknown");
    }

    @Test
    void aSelectionOutsideThreeToFifteenSecondsIsRefusedBeforeAnythingIsStored() {
        assertThatThrownBy(() -> SectionEditService.validate(section, List.of(), "brighter", bd(1), bd(3)))
                .hasMessageContaining("between 3 and 15 seconds");
        assertThatThrownBy(() -> SectionEditService.validate(section, List.of(), "brighter", bd(0), bd(16)))
                .hasMessageContaining("between 3 and 15 seconds");
        SectionEditService.validate(section, List.of(), "brighter", bd(2), bd(4.9)); // a frame short of 3 s is fine
    }

    @Test
    void anEmptyInstructionOrTooManyReferenceImagesIsRefused() {
        assertThatThrownBy(() -> SectionEditService.validate(section, List.of(), " ", null, null))
                .hasMessageContaining("Say what to change");
        MockMultipartFile image = new MockMultipartFile("referenceImages", "a.png", "image/png", new byte[]{1});
        assertThatThrownBy(() -> SectionEditService.validate(section, List.of(image, image, image, image, image), "x", null, null))
                .hasMessageContaining("at most 4");
    }

    @Test
    void theQueuedEditEnlargesASmallSectionSendsItWithItsImagesAndStoresTheResult() throws Exception {
        assumeTrue(runs("ffmpeg", "-version"), "ffmpeg not installed");
        Path small = dir.resolve("small.mp4");
        assumeTrue(runs("ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i", "testsrc2=size=480x854:rate=30:duration=4",
                "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=4",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", small.toString()));

        UUID editId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        SectionEdit edit = SectionEdit.builder().editId(editId).tenantId(tenantId).status(FilmRenderStatus.QUEUED)
                .model("fal-ai/kling-video/o3/pro/video-to-video/edit").prompt("Make @Video1 golden hour")
                .keepAudio(true).bucket("clips").sectionObjectKey("section-edits/x/section.mp4")
                .referenceObjectKeys("section-edits/x/image-1.png").build();
        SectionEditRepository repo = mock(SectionEditRepository.class);
        when(repo.findById(editId)).thenReturn(Optional.of(edit));
        ClipObjectStore store = mock(ClipObjectStore.class);
        doAnswer(inv -> { Files.copy(small, inv.<Path>getArgument(2)); return null; })
                .when(store).download(eq("clips"), eq("section-edits/x/section.mp4"), any(Path.class));
        when(store.presignedUrl(anyString(), anyString())).thenAnswer(inv -> "https://minio/" + inv.getArgument(1));
        KlingSectionEditor kling = mock(KlingSectionEditor.class);
        when(kling.edit(any(), any(), anyString(), any(), anyString(), anyBoolean(), anyDouble(), anyString()))
                .thenReturn("https://fal/edited.mp4");
        ShotClipVersionService fetcher = mock(ShotClipVersionService.class);
        doAnswer(inv -> { Files.copy(small, inv.<Path>getArgument(1)); return null; })
                .when(fetcher).fetch(eq("https://fal/edited.mp4"), any(Path.class));
        Path[] enlarged = new Path[1];
        doAnswer(inv -> { enlarged[0] = Files.copy(inv.<Path>getArgument(1), dir.resolve("enlarged.mp4")); return null; })
                .when(store).upload(eq("section-edits/%s/section-720.mp4".formatted(editId)), any(Path.class));

        new SectionEditService(repo, store, new FfmpegClipProcessor(300, 30), fetcher, kling,
                mock(SectionEditRequestedPublisher.class)).edit(editId);

        assertThat(new FfmpegClipProcessor(300, 30).probe(enlarged[0]).width()).isEqualTo(720);
        verify(kling).edit(eq(tenantId), eq(null),
                eq("https://minio/section-edits/%s/section-720.mp4".formatted(editId)),
                eq(List.of("https://minio/section-edits/x/image-1.png")),
                eq("Make @Video1 golden hour"), eq(true), anyDouble(), eq("section-edit-" + editId));
        verify(store).upload(eq("section-edits/%s/result.mp4".formatted(editId)), any(Path.class));
        verify(store, never()).upload(eq("section-edits/x/section.mp4"), any(Path.class));
    }

    private static BigDecimal bd(double value) {
        return BigDecimal.valueOf(value);
    }

    private static boolean runs(String... command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor() == 0;
        } catch (Exception ex) {
            return false;
        }
    }
}
