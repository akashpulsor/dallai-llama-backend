package com.dalai.llama.postprod.service.cardvideo;

import com.dalai.llama.postprod.kafka.CardVideoRenderRequestedEvent.Caption;
import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A card's recording becomes a timed frame list, captions become ASS, and ffmpeg makes the MP4. */
class CardVideoRendererTest {

    @TempDir Path dir;

    private ChromeRecorder.Recording recording(long start, long... at) throws Exception {
        List<ChromeRecorder.Frame> frames = new ArrayList<>();
        for (int i = 0; i < at.length; i++) {
            Path f = dir.resolve("f" + i + ".jpg");
            Files.writeString(f, "x");
            frames.add(new ChromeRecorder.Frame(f, at[i]));
        }
        return new ChromeRecorder.Recording(frames, start);
    }

    @Test
    void framesBeforeTheCardStartedAreDroppedAndEachLastsUntilTheNext() throws Exception {
        Path list = dir.resolve("frames.ffconcat");
        double seconds = CardVideoRenderer.writeConcat(recording(10_000, 9_000, 10_200, 10_700, 12_000), list);

        String text = Files.readString(list);
        assertThat(text).doesNotContain("f0.jpg");
        assertThat(text).contains("duration 0.700", "duration 1.300", "duration 0.500"); // f1 from the start
        assertThat(seconds).isEqualTo(2.5);
    }

    @Test
    void aCardThatNeverDrewFails() throws Exception {
        assertThatThrownBy(() -> CardVideoRenderer.writeConcat(recording(10_000, 9_000), dir.resolve("x")))
                .hasMessageContaining("did not draw");
    }

    @Test
    void captionsAreTimedAndCannotCarryAssCodes() {
        String ass = CardVideoRenderer.ass(List.of(new Caption("Ananya {\\b0}weds Kabir", 1.5, 3), new Caption("  ", 5, 2)));
        assertThat(ass).contains("PlayResX: 720", "Style: Card,Hind,");
        assertThat(ass).contains("Dialogue: 0,0:00:01.50,0:00:04.50,Card,,0,0,0,,Ananya (b0)weds Kabir");
        assertThat(ass.lines().filter(l -> l.startsWith("Dialogue")).count()).isEqualTo(1);
        assertThat(CardVideoRenderer.time(75.25)).isEqualTo("0:01:15.25");
    }

    @Test
    void ffmpegMakesAVerticalVideoOfTheExactLengthWithSoundAndCaptions() throws Exception {
        assumeTrue(runs("ffmpeg", "-version"), "ffmpeg not installed");
        long start = 1_000_000;
        List<ChromeRecorder.Frame> frames = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Path f = dir.resolve("p" + i + ".jpg");
            assumeTrue(runs("ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i",
                    "color=c=0x" + (i % 2 == 0 ? "f7e7c6" : "1b4332") + ":s=720x1280", "-frames:v", "1", f.toString()));
            frames.add(new ChromeRecorder.Frame(f, start + i * 700L));
        }
        Path list = dir.resolve("frames.ffconcat");
        double seconds = CardVideoRenderer.writeConcat(new ChromeRecorder.Recording(frames, start), list);
        Path captions = dir.resolve("c.ass");
        Files.writeString(captions, CardVideoRenderer.ass(List.of(new Caption("सादर आमंत्रित", 0, 2))));
        Path out = dir.resolve("card.mp4");

        new FfmpegClipProcessor(120, 30).cardVideo(list, captions, null, seconds, out);

        String probe = output("ffprobe", "-v", "error", "-show_entries", "stream=codec_type,width,height:format=duration",
                "-of", "default=nw=1", out.toString());
        assertThat(probe).contains("width=720", "height=1280", "codec_type=audio");
        double duration = Double.parseDouble(probe.lines().filter(l -> l.startsWith("duration=")).findFirst().orElseThrow().substring(9));
        assertThat(duration).isBetween(seconds - 0.1, seconds + 0.1);
    }

    static boolean runs(String... command) {
        try {
            Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    static String output(String... command) throws Exception {
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        p.waitFor();
        return out;
    }
}
