package com.dalai.llama.postprod.service.clip;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The ffmpeg steps a language version uses, run for real: the dialogue-only track, finding speech
 * in a recording, and putting lip-synced stretches back into the film without moving anything. */
class FfmpegDubTest {

    private final FfmpegClipProcessor ffmpeg = new FfmpegClipProcessor(300, 30);

    @Test
    void silencesReportedByFfmpegBecomeTheSpokenStretchesBetweenThem() {
        String output = """
                [silencedetect @ 0x1] silence_start: 0
                [silencedetect @ 0x1] silence_end: 1.02 | silence_duration: 1.02
                [silencedetect @ 0x1] silence_start: 2.5
                [silencedetect @ 0x1] silence_end: 3.4 | silence_duration: 0.9
                [silencedetect @ 0x1] silence_start: 5.1
                """;
        List<double[]> spans = FfmpegClipProcessor.spansFromSilence(output, 6);
        assertThat(spans).hasSize(2);
        assertThat(spans.get(0)).containsExactly(1.02, 2.5);
        assertThat(spans.get(1)).containsExactly(3.4, 5.1);
        assertThat(FfmpegClipProcessor.spansFromSilence("", 4)).hasSize(1);
    }

    @Test
    void theSpliceGraphKeepsEveryOriginalStretchAndFitsEachClipToItsSpan() {
        String graph = FfmpegClipProcessor.spliceFilter(List.of(new double[]{1, 2}, new double[]{4, 5}), 6, 640, 360, 30);
        assertThat(graph).startsWith("[0:v]split=3[o0][o1][o2];")
                .contains("[o0]trim=start=0.000:end=1.000")
                .contains("[1:v]scale=640:360,setsar=1,fps=30.000,tpad=stop_mode=clone:stop_duration=1.000,trim=duration=1.000")
                .contains("[o2]trim=start=5.000,")
                .endsWith("concat=n=5:v=1:a=0[v]");
        String whole = FfmpegClipProcessor.spliceFilter(List.<double[]>of(new double[]{0, 6}), 6, 640, 360, 30);
        assertThat(whole).contains("[o0]nullsink;").endsWith("concat=n=1:v=1:a=0[v]");
    }

    @Test
    void aStretchIsCutOutSyncedAndPutBackWithTheFilmKeepingItsLengthAndSound(@TempDir Path dir) throws Exception {
        assumeTrue(SectionEditServiceTest.runs("ffmpeg", "-version"), "ffmpeg not installed");
        Path film = dir.resolve("film.mp4");
        assumeTrue(SectionEditServiceTest.runs("ffmpeg", "-y", "-v", "error",
                "-f", "lavfi", "-i", "testsrc2=size=640x360:rate=30:duration=6",
                "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000:duration=6",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", film.toString()));
        Path tone = dir.resolve("tone.wav");
        assumeTrue(SectionEditServiceTest.runs("ffmpeg", "-y", "-v", "error",
                "-f", "lavfi", "-i", "sine=frequency=300:sample_rate=48000:duration=1", tone.toString()));

        // The dialogue alone: one line placed at 2 s over 6 s of silence; speech found where it is.
        Path dialogue = dir.resolve("dialogue.wav");
        ffmpeg.audioTrack(List.of(new FilmAudioTrack(tone.toString(), 2000, 0, 0, 0, null)), 6, dialogue);
        assertThat(ffmpeg.probe(dialogue).durationSeconds().doubleValue()).isCloseTo(6, within(0.1));
        List<double[]> speech = ffmpeg.speechSpans(dialogue, 6);
        assertThat(speech).hasSize(1);
        assertThat(speech.get(0)[0]).isCloseTo(2, within(0.1));
        assertThat(speech.get(0)[1]).isCloseTo(3, within(0.1));

        // A "synced" clip a little short and a different size: fitted to its span, film unchanged in length.
        Path picture = dir.resolve("span.mp4");
        ffmpeg.cutPicture(film, 2, 1.5, picture);
        assertThat(ffmpeg.probe(picture).hasAudio()).isFalse();
        Path synced = dir.resolve("synced.mp4");
        assumeTrue(SectionEditServiceTest.runs("ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i",
                "color=c=red:size=320x180:rate=25:duration=1.2", "-c:v", "libx264", "-pix_fmt", "yuv420p", synced.toString()));
        Path output = dir.resolve("out.mp4");
        ffmpeg.splice(film, List.of(new FfmpegClipProcessor.SplicedSpan(2, 3.5, synced)), 6, 640, 360, 30, output);
        ClipProbe probe = ffmpeg.probe(output);
        assertThat(probe.isPlayable()).isTrue();
        assertThat(probe.hasAudio()).isTrue();
        assertThat(probe.width()).isEqualTo(640);
        assertThat(probe.durationSeconds().doubleValue()).isCloseTo(6, within(0.15));
    }
}
