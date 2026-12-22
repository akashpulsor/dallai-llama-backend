package com.dalai.llama.postprod.service.cardvideo;

import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/** Records a real card page in real Chrome and makes the MP4. Run by hand:
 * CARD_VIDEO_LIVE_URL=http://127.0.0.1:5181/w/demo?autoplay=1 CHROME_BIN=... mvn test -Dtest=ChromeRecorderLiveTest */
@EnabledIfEnvironmentVariable(named = "CARD_VIDEO_LIVE_URL", matches = ".+")
class ChromeRecorderLiveTest {

    @Test
    void recordsTheCardPlayingItselfIntoAVideo() throws Exception {
        Path work = Files.createTempDirectory("card-video-live-");
        ChromeRecorder.Recording rec = new ChromeRecorder(System.getenv().getOrDefault("CHROME_BIN", "/usr/bin/google-chrome"))
                .record(System.getenv("CARD_VIDEO_LIVE_URL"), work, Duration.ofSeconds(90));
        assertThat(rec.frames()).hasSizeGreaterThan(100);
        Path list = work.resolve("frames.ffconcat");
        double seconds = CardVideoRenderer.writeConcat(rec, list);
        Path out = Path.of(System.getenv().getOrDefault("CARD_VIDEO_LIVE_OUT", work.resolve("card.mp4").toString()));
        Path captions = work.resolve("c.ass");
        Files.writeString(captions, CardVideoRenderer.ass(java.util.List.of(
                new com.dalai.llama.postprod.kafka.CardVideoRenderRequestedEvent.Caption("You're invited", 0.5, 3),
                new com.dalai.llama.postprod.kafka.CardVideoRenderRequestedEvent.Caption("सादर आमंत्रित", 8, 3))));
        new FfmpegClipProcessor(300, 30).cardVideo(list, captions, System.getenv("CARD_VIDEO_LIVE_MUSIC"), seconds, out);
        System.out.printf("frames=%d seconds=%.1f out=%s bytes=%d%n", rec.frames().size(), seconds, out, Files.size(out));
        assertThat(seconds).isBetween(15.0, 60.0);
    }
}
