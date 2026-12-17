package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.service.clip.finish.JoinedShot;
import com.dalai.llama.postprod.service.clip.finish.ShotTimeline;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Real ffmpeg: every transition a creator can pick renders, a long film renders piece by piece, and
 * an effect ffmpeg cannot draw becomes a cut instead of a failed film. Skipped without ffmpeg.
 */
class FilmBlendLiveTest {

    @TempDir
    static Path dir;
    private static Path film;
    private final FfmpegClipProcessor ffmpeg = new FfmpegClipProcessor(300, 30);

    @BeforeAll
    static void joinFifteenShots() throws Exception {
        assumeTrue(runs("ffmpeg", "-version"), "ffmpeg not installed");
        film = dir.resolve("film.mp4");
        assumeTrue(runs("ffmpeg", "-y", "-v", "error",
                "-f", "lavfi", "-i", "testsrc2=size=180x320:rate=30:duration=30",
                "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=30",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", film.toString()));
    }

    @ParameterizedTest
    @EnumSource(value = FilmTransition.class, mode = EnumSource.Mode.EXCLUDE, names = "CUT")
    void everyTransitionRendersToTheTimelinesLength(FilmTransition transition) throws Exception {
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(1, 2), new JoinedShot(2, 2), new JoinedShot(3, 3)), 0.5);
        Path out = Files.createDirectories(dir.resolve(transition.name())).resolve("finished.mp4");

        ffmpeg.finish(film, timeline, transition, null, out);

        assertLength(out, timeline.totalSeconds());
    }

    @Test
    void aLongFilmRendersPieceByPieceAndCleansUp() throws Exception {
        List<JoinedShot> shots = new ArrayList<>();
        IntStream.range(0, 15).forEach(i -> shots.add(new JoinedShot(i + 1, 2)));
        ShotTimeline timeline = new ShotTimeline(shots, 0.4);
        Path work = Files.createDirectories(dir.resolve("long"));

        ffmpeg.finish(film, timeline, FilmTransition.SLIDE_LEFT, null, work.resolve("finished.mp4"));

        assertLength(work.resolve("finished.mp4"), timeline.totalSeconds());
        try (var left = Files.list(work)) {
            assertThat(left.map(p -> p.getFileName().toString())).containsExactly("finished.mp4");
        }
    }

    @Test
    void anEffectFfmpegCannotDrawBecomesACutOfTheSameLength() throws Exception {
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(1, 2), new JoinedShot(2, 2)), 0.4);
        Path out = Files.createDirectories(dir.resolve("broken")).resolve("finished.mp4");

        ffmpeg.blend(film, timeline, "no-such-effect", null, out);

        assertLength(out, timeline.totalSeconds());
    }

    private void assertLength(Path out, double seconds) {
        var probe = ffmpeg.probe(out);
        assertThat(probe.isPlayable()).isTrue();
        assertThat(probe.hasAudio()).isTrue();
        assertThat(probe.durationSeconds().doubleValue()).isCloseTo(seconds, within(0.08));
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
