package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.service.clip.ClipProcessingException;
import com.dalai.llama.postprod.service.clip.FfmpegClipProcessor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The step between joining the shots and mixing the soundtrack: blends the joins and burns in the
 * captions, in ONE encode so the picture loses a generation once, not once per effect.
 *
 * <p>A plain finish costs nothing -- the joined film is returned untouched.
 */
@Slf4j
@Service
public class FilmFinishService {

    private final FfmpegClipProcessor ffmpeg;
    private final Map<CaptionStyle, CaptionRenderer> renderers;

    public FilmFinishService(FfmpegClipProcessor ffmpeg, List<CaptionRenderer> renderers) {
        this.ffmpeg = ffmpeg;
        this.renderers = renderers.stream().collect(Collectors.toMap(CaptionRenderer::style, Function.identity()));
    }

    public Path finish(Path joined, List<JoinedShot> shots, FilmFinish finish, int width, int height) {
        if (finish.isPlain()) {
            return joined;
        }
        ShotTimeline timeline = new ShotTimeline(shots, finish.transition().blends() ? finish.transitionSeconds() : 0);
        Path captions = writeCaptions(timeline, finish, width, height, joined.getParent());
        if (!timeline.blends() && captions == null) {
            return joined;
        }
        Path output = joined.resolveSibling("film-finished.mp4");
        ffmpeg.finish(joined, timeline, finish.transition(), captions, output);
        log.info("Finished film transition={} blend={}s captions={}", finish.transition(),
                timeline.blendSeconds(), captions != null);
        return output;
    }

    /** The subtitle script for this film, or null when there is nothing to burn in. */
    private Path writeCaptions(ShotTimeline timeline, FilmFinish finish, int width, int height, Path workDir) {
        if (!finish.hasCaptions()) {
            return null;
        }
        CaptionRenderer renderer = renderers.get(finish.captionStyle());
        List<TimedCaption> placed = timeline.place(finish.captions());
        if (renderer == null || placed.isEmpty()) {
            return null;
        }
        Path script = workDir.resolve("captions.ass");
        try {
            Files.writeString(script, renderer.render(placed, width, height), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new ClipProcessingException("Could not write the captions", ex);
        }
        return script;
    }
}
