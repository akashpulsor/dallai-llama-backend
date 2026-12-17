package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.service.clip.ClipProcessingException;
import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The step between joining the shots and mixing the soundtrack: blends the joins and burns in the
 * captions, in ONE encode so the picture loses a generation once, not once per effect.
 *
 * <p>A plain finish costs nothing -- the joined film is returned untouched.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FilmFinishService {

    private final FfmpegClipProcessor ffmpeg;
    private final CaptionScriptWriter captionScriptWriter;

    /** The film's clock: where each shot sits once the joins are blended. Built once per film and
     * shared, so captions and the soundtrack land on the same moments as the picture. */
    public static ShotTimeline timeline(java.util.List<JoinedShot> shots, FilmFinish finish) {
        return new ShotTimeline(shots, finish.transition().blends() ? finish.transitionSeconds() : 0);
    }

    public Path finish(Path joined, ShotTimeline timeline, FilmFinish finish, int width, int height) {
        if (finish.isPlain()) {
            return joined;
        }
        Path captions = writeCaptions(timeline, finish, width, height, joined.getParent());
        if (!timeline.blends() && captions == null) {
            return joined;
        }
        Path output = joined.resolveSibling("film-finished.mp4");
        try {
            ffmpeg.finish(joined, timeline, finish.transition(), captions, output);
        } catch (ClipProcessingException ex) {
            // The film itself rendered; a finish that fails must not cost the creator it. Without the
            // captions first (blends keep the clock the soundtrack is placed on), then as joined.
            log.warn("Film finish failed transition={} captions={}: {}", finish.transition(), captions != null,
                    ex.getMessage());
            if (captions == null || !timeline.blends()) {
                return joined;
            }
            try {
                ffmpeg.finish(joined, timeline, finish.transition(), null, output);
            } catch (ClipProcessingException again) {
                log.warn("Film finish failed again without captions; keeping the joined film: {}", again.getMessage());
                return joined;
            }
        }
        log.info("Finished film transition={} blend={}s captions={}", finish.transition(),
                timeline.blendSeconds(), captions != null);
        return output;
    }

    /** The subtitle script for this film, or null when there is nothing to burn in. */
    private Path writeCaptions(ShotTimeline timeline, FilmFinish finish, int width, int height, Path workDir) {
        if (!finish.hasCaptions()) {
            return null;
        }
        Optional<String> script = captionScriptWriter.write(timeline.place(finish.captions()),
                finish.captionStyle(), finish.captionFont(), finish.captionMotion(), width, height);
        if (script.isEmpty()) {
            return null;
        }
        Path file = workDir.resolve("captions.ass");
        try {
            Files.writeString(file, script.get(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new ClipProcessingException("Could not write the captions", ex);
        }
        return file;
    }
}
