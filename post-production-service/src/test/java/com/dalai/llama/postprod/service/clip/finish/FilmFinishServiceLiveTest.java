package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.dto.FilmFinishRequest;
import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;
import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Runs the real ffmpeg on a real three-shot film. Skipped where ffmpeg is not installed. */
class FilmFinishServiceLiveTest {

    private static final List<JoinedShot> SHOTS = List.of(new JoinedShot(1, 2), new JoinedShot(2, 2), new JoinedShot(3, 3));

    @TempDir
    static Path dir;
    private static Path film;
    private final FfmpegClipProcessor ffmpeg = new FfmpegClipProcessor(120, 30);
    private final FilmFinishService service = new FilmFinishService(ffmpeg, new CaptionScriptWriter(List.of(
            new ReelCaptionLook(), new ElegantCaptionLook(), new BoxedCaptionLook())));

    @BeforeAll
    static void joinThreeShots() throws Exception {
        assumeTrue(runs("ffmpeg", "-version"), "ffmpeg not installed");
        film = dir.resolve("film.mp4");
        assumeTrue(runs("ffmpeg", "-y", "-v", "error",
                "-f", "lavfi", "-i", "testsrc2=size=360x640:rate=30:duration=7",
                "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=7",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", film.toString()));
    }

    @Test
    void crossfadedAndCaptionedFilmIsShorterByTheBlendsAndKeepsItsSound() {
        FilmFinish finish = FilmFinish.of(new FilmFinishRequest(FilmTransition.CROSSFADE, 0.4, CaptionStyle.REEL,
                List.of(new CaptionLine("Haldi ki khushboo", 1, null, null),
                        new CaptionLine("Forever yours", null, 3.0, 4.5, CaptionStyle.ELEGANT, CaptionFont.GREAT_VIBES),
                        new CaptionLine("सात जन्मों का साथ", 3, null, null, CaptionStyle.BOXED, null))));
        Path finished = service.finish(film, FilmFinishService.timeline(SHOTS, finish), finish, 360, 640);

        var probe = ffmpeg.probe(finished);
        assertThat(probe.isPlayable()).isTrue();
        assertThat(probe.durationSeconds().doubleValue()).isCloseTo(6.2, within(0.1));
        assertThat(probe.hasAudio()).isTrue();
        assertThat(Files.exists(dir.resolve("captions.ass"))).isTrue();
    }

    @Test
    void aPlainFinishHandsBackTheJoinedFilmUntouched() {
        assertThat(service.finish(film, FilmFinishService.timeline(SHOTS, FilmFinish.PLAIN), FilmFinish.PLAIN, 360, 640))
                .isEqualTo(film);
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
