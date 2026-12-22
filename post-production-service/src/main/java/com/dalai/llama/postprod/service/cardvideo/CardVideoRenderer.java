package com.dalai.llama.postprod.service.cardvideo;

import com.dalai.llama.postprod.kafka.CardVideoRenderRequestedEvent;
import com.dalai.llama.postprod.kafka.CardVideoRenderRequestedEvent.Caption;
import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor;
import io.minio.MinioClient;
import io.minio.UploadObjectArgs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * An invitation card as a video: Chrome records the card playing itself (ChromeRecorder), the
 * frames become a 30 fps picture with the couple's captions burnt in and their card's song under
 * it (FfmpegClipProcessor.cardVideo), and the MP4 goes to the object key pre-production chose.
 */
@Slf4j
@Service
public class CardVideoRenderer {

    private final ChromeRecorder recorder;
    private final FfmpegClipProcessor ffmpeg;
    private final MinioClient minio;
    private final Duration max;

    public CardVideoRenderer(FfmpegClipProcessor ffmpeg, @Qualifier("minioClient") MinioClient minio,
                             @Value("${post-production.card-video.chrome-path}") String chromePath,
                             @Value("${post-production.card-video.max-seconds:90}") int maxSeconds) {
        this.recorder = new ChromeRecorder(chromePath);
        this.ffmpeg = ffmpeg;
        this.minio = minio;
        this.max = Duration.ofSeconds(maxSeconds);
    }

    /** Records, composes and uploads; returns the video's length in seconds. */
    public double render(CardVideoRenderRequestedEvent e) throws Exception {
        Path work = Files.createTempDirectory("card-video-");
        try {
            ChromeRecorder.Recording rec = recorder.record(e.pageUrl(), work, max);
            Path concat = work.resolve("frames.ffconcat");
            double seconds = writeConcat(rec, concat);
            Path captions = null;
            if (e.captions() != null && !e.captions().isEmpty()) {
                captions = work.resolve("captions.ass");
                Files.writeString(captions, ass(e.captions()), StandardCharsets.UTF_8);
            }
            Path out = work.resolve("card-video.mp4");
            ffmpeg.cardVideo(concat, captions, e.musicUrl(), seconds, out);
            minio.uploadObject(UploadObjectArgs.builder().bucket(e.bucket()).object(e.objectKey())
                    .filename(out.toString()).contentType("video/mp4").build());
            log.info("card_video.done render={} frames={} seconds={} bytes={}", e.renderId(), rec.frames().size(),
                    seconds, Files.size(out));
            return seconds;
        } finally {
            FileSystemUtils.deleteRecursively(work);
        }
    }

    /**
     * The ffmpeg concat list: frames painted from the card's start on, each shown until the next
     * one was painted (Chrome only sends a frame when something changed). Returns the length.
     */
    static double writeConcat(ChromeRecorder.Recording rec, Path file) throws Exception {
        List<ChromeRecorder.Frame> frames = rec.frames().stream().filter(f -> f.epochMs() >= rec.startEpochMs() - 50).toList();
        if (frames.size() < 2) throw new IllegalStateException("The card did not draw");
        StringBuilder s = new StringBuilder("ffconcat version 1.0\n");
        for (int i = 0; i < frames.size(); i++) {
            ChromeRecorder.Frame f = frames.get(i);
            long next = i + 1 < frames.size() ? frames.get(i + 1).epochMs() : f.epochMs() + 500;
            // The first frame stands in from the card's start, so captions timed from 0 line up.
            long from = i == 0 ? rec.startEpochMs() : f.epochMs();
            s.append("file '").append(f.file().toAbsolutePath().toString().replace("\\", "/")).append("'\n")
                    .append(String.format(Locale.ROOT, "duration %.3f%n", Math.max(1, next - from) / 1000.0));
        }
        s.append("file '").append(frames.get(frames.size() - 1).file().toAbsolutePath().toString().replace("\\", "/")).append("'\n");
        Files.writeString(file, s.toString(), StandardCharsets.UTF_8);
        return (frames.get(frames.size() - 1).epochMs() + 500 - rec.startEpochMs()) / 1000.0;
    }

    /**
     * The couple's captions as an ASS subtitle file for a 720 x 1280 picture: white Hind Bold (it
     * has Devanagari) on a dark box, near the bottom, above where phones put their controls.
     */
    static String ass(List<Caption> captions) {
        StringBuilder s = new StringBuilder("""
                [Script Info]
                ScriptType: v4.00+
                PlayResX: 720
                PlayResY: 1280
                WrapStyle: 0

                [V4+ Styles]
                Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
                Style: Card,Hind,46,&H00FFFFFF,&H00FFFFFF,&H8C000000,&H8C000000,-1,0,0,0,100,100,0,0,3,14,0,2,60,60,190,1

                [Events]
                Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                """);
        for (Caption c : captions) {
            String text = c.text() == null ? "" : c.text().strip();
            if (text.isEmpty()) continue;
            text = text.replace("\\", "").replace("{", "(").replace("}", ")").replace("\n", " ");
            s.append("Dialogue: 0,").append(time(c.at())).append(',').append(time(c.at() + c.seconds()))
                    .append(",Card,,0,0,0,,").append(text).append('\n');
        }
        return s.toString();
    }

    static String time(double seconds) {
        long cs = Math.round(Math.max(0, seconds) * 100);
        return String.format(Locale.ROOT, "%d:%02d:%02d.%02d", cs / 360000, (cs / 6000) % 60, (cs / 100) % 60, cs % 100);
    }
}
