package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.service.clip.finish.FinishPiece;
import com.dalai.llama.postprod.service.clip.finish.ShotTimeline;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * Every ffmpeg operation this service performs on a clip, in one place.
 *
 * <p>The filters themselves are small; what is worth centralising is everything around them. Each of
 * these was learned from a specific failure and has to be applied identically everywhere:
 *
 * <ul>
 *   <li><b>apad before shortest.</b> {@code -shortest} alone ends the output at the SHORTER stream,
 *       so a 3.6s take on a 4s picture cuts the picture to 3.6s. apad runs the audio on as silence
 *       and shortest then stops at the picture.</li>
 *   <li><b>Silence is a track, not an absent one.</b> The film is assembled with a concat filter
 *       that demands an audio stream on every input, so a clip with no track passes here and fails
 *       the whole assembly later, far from the cause.</li>
 *   <li><b>The whole of ffmpeg's output on failure.</b> ffmpeg reports an error partway through and
 *       then carries on printing progress, so the last line is usually a stats line -- raising only
 *       that threw the cause away and made these failures undiagnosable for days.</li>
 * </ul>
 */
@Slf4j
@Component
public class FfmpegClipProcessor {

    private final int timeoutSeconds;
    private final int joinFrameRate;

    public FfmpegClipProcessor(
            @Value("${post-production.ffmpeg.timeout-seconds:600}") int timeoutSeconds,
            @Value("${post-production.ffmpeg.join-frame-rate:30}") int joinFrameRate) {
        this.timeoutSeconds = timeoutSeconds;
        // The frame rate every shot is brought to before a film is joined. 30 rather than 24 so that
        // a 30fps source is not thinned: duplicating frames to raise a 24fps clip costs nothing you
        // can see, dropping one in five to lower a 30fps clip does.
        this.joinFrameRate = joinFrameRate;
    }

    /**
     * The picture untouched, carrying {@code audio} instead of whatever it came with.
     *
     * <p>{@code -map 0:v -map 1:a} takes the picture from one input and the sound from the other,
     * which is what DROPS the original rather than mixing the two: a line the model half-spoke
     * underneath the line it should have spoken is worse than either alone. The video is
     * stream-copied, so the picture is bit-identical to what was generated and paid for.
     */
    /** The picture brought to exactly {@code targetSeconds} by retiming alone (no frames invented,
     * no trimming), silent. After a model has slowed a clip by a whole factor, this lands it on the
     * shot's exact length. */
    public void fitLength(Path clip, double targetSeconds, double frameRate, Path output) {
        ClipProbe source = probe(clip);
        if (source.durationSeconds() == null || source.durationSeconds().signum() <= 0) {
            throw new ClipProcessingException("Could not measure the clip's length, so it cannot be fitted");
        }
        double factor = targetSeconds / source.durationSeconds().doubleValue();
        String fps = String.format(Locale.ROOT, "%.3f", frameRate > 0 ? frameRate : 30);
        run(List.of("ffmpeg", "-y", "-i", clip.toString(),
                "-filter:v", "setpts=" + String.format(Locale.ROOT, "%.6f", factor) + "*PTS,fps=" + fps,
                "-an", "-c:v", "libx264", "-pix_fmt", "yuv420p",
                "-t", String.format(Locale.ROOT, "%.3f", targetSeconds), output.toString()));
    }

    /** {@code video}'s picture with {@code audioSource}'s soundtrack (none if it has none). */
    public void keepAudioFrom(Path video, Path audioSource, Path output) {
        run(List.of("ffmpeg", "-y", "-i", video.toString(), "-i", audioSource.toString(),
                "-map", "0:v:0", "-map", "1:a:0?", "-c:v", "copy", "-c:a", "aac", "-shortest", output.toString()));
    }

    public void replaceAudio(Path clip, Path audio, Path output) {
        run(List.of("ffmpeg", "-y", "-i", clip.toString(), "-i", audio.toString(),
                "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac",
                "-af", "apad", "-shortest", output.toString()));
    }

    /**
     * The shot's takes as one track: each held back to its line's planned start, then mixed at full
     * level. One per line in a multi-line shot -- two speakers, or one speaking twice around an
     * action -- so every line is heard where it was planned, not just the newest on the first frame.
     */
    public void combineTakes(List<Path> takes, List<Double> startSeconds, Path output) {
        List<String> cmd = new java.util.ArrayList<>(List.of("ffmpeg", "-y"));
        for (Path take : takes) cmd.addAll(List.of("-i", take.toString()));
        cmd.addAll(List.of("-filter_complex", combineFilter(startSeconds), "-map", "[a]",
                "-c:a", "pcm_s16le", output.toString()));
        run(cmd);
    }

    /** The filter graph for {@link #combineTakes}: take n delayed to its start, all mixed without the
     * level drop amix applies by default. Package-private for tests. */
    static String combineFilter(List<Double> startSeconds) {
        StringBuilder graph = new StringBuilder();
        StringBuilder inputs = new StringBuilder();
        for (int i = 0; i < startSeconds.size(); i++) {
            graph.append('[').append(i).append(":a]").append(delayed(startSeconds.get(i)))
                    .append("aformat=sample_rates=48000:channel_layouts=stereo[t").append(i).append("];");
            inputs.append("[t").append(i).append(']');
        }
        return graph.append(inputs).append("amix=inputs=").append(startSeconds.size())
                .append(":duration=longest:normalize=0[a]").toString();
    }

    /** An adelay that holds a take back until its line's planned start, for every channel. Empty
     * at 0, so a take that starts on the first frame is untouched. Package-private for tests. */
    static String delayed(double startSeconds) {
        long ms = Math.round(Math.max(0, startSeconds) * 1000);
        return ms == 0 ? "" : "adelay=delays=" + ms + ":all=1,";
    }

    /**
     * The same picture stretched to {@code targetSeconds}, carrying silence.
     *
     * <p>{@code setpts} rewrites presentation timestamps, so no frames are invented -- a 2s clip
     * asked for 3s plays its existing frames 1.5x slower. That reads as slow motion, which is the
     * point when the shot was deliberately generated short to save money, and is why this is a
     * previewable version rather than something applied automatically.
     *
     * <p>The video is re-encoded (timestamps changed, so copy is not available) and the audio is
     * replaced with silence rather than stretched: {@code atempo} on speech is exactly what makes
     * a retimed shot sound wrong, and the DUBBED cut downstream puts the cloned line back at
     * normal speed. Refuses to speed a clip up or to work from an unmeasurable source -- both
     * would silently produce something other than what was asked for.
     */
    public void retime(Path clip, int targetSeconds, Path output) {
        if (targetSeconds <= 0) {
            throw new ClipProcessingException("Target length must be a positive number of seconds");
        }
        ClipProbe source = probe(clip);
        if (source.durationSeconds() == null || source.durationSeconds().signum() <= 0) {
            throw new ClipProcessingException("Could not measure the clip's length, so it cannot be retimed");
        }
        double current = source.durationSeconds().doubleValue();
        double factor = targetSeconds / current;
        if (factor < 1.0) {
            throw new ClipProcessingException(
                    "Retime only lengthens a clip -- this one is already %.2fs, longer than the %ds asked for"
                            .formatted(current, targetSeconds));
        }
        run(List.of("ffmpeg", "-y", "-i", clip.toString(),
                "-f", "lavfi", "-i", "anullsrc=channel_layout=stereo:sample_rate=48000",
                "-filter:v", "setpts=" + String.format(java.util.Locale.ROOT, "%.6f", factor) + "*PTS",
                "-map", "0:v:0", "-map", "1:a:0",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac",
                "-t", String.valueOf(targetSeconds), output.toString()));
    }

    /**
     * One render that does the whole experiment: optionally stretch the picture, then lay on the
     * dubbed line, the background music, both, or neither.
     *
     * <p>This exists because the parts were only testable by committing to them. Retiming wrote a
     * version, dubbing wrote another, and the creator could not hear the combination until both
     * were saved. Here the combination is produced first and kept only if it works.
     *
     * <p>Mixing rules that matter: the dub is never time-stretched -- it plays at normal speed over
     * slowed picture, which is the entire reason this approach sounds right. Music is ducked well
     * under a present dub ({@code 0.25}) and sits at {@code 0.6} when it is the only track, and
     * both are padded then cut to the video with {@code -shortest} so a 3s bed over a 2s picture
     * does not extend the clip. Silence is substituted when neither is asked for, because the
     * film's concat filter requires an audio stream on every input.
     *
     * @param targetSeconds null leaves the picture at its own length.
     */
    public void mix(Path clip, Path dubAudio, Path musicAudio, Integer targetSeconds, Path output) {
        List<String> cmd = new java.util.ArrayList<>(List.of("ffmpeg", "-y", "-i", clip.toString()));
        List<String> audioLabels = addAudioInputs(cmd, dubAudio, musicAudio);

        StringBuilder filter = new StringBuilder();
        String videoOut = "0:v";
        if (targetSeconds != null) {
            ClipProbe source = probe(clip);
            if (source.durationSeconds() == null || source.durationSeconds().signum() <= 0) {
                throw new ClipProcessingException("Could not measure the clip's length, so it cannot be retimed");
            }
            double factor = targetSeconds / source.durationSeconds().doubleValue();
            if (factor < 1.0) {
                throw new ClipProcessingException(
                        "Retime only lengthens a clip -- this one is already %.2fs, longer than the %ds asked for"
                                .formatted(source.durationSeconds().doubleValue(), targetSeconds));
            }
            filter.append("[0:v]setpts=")
                    .append(String.format(java.util.Locale.ROOT, "%.6f", factor))
                    .append("*PTS[v];");
            videoOut = "v";
        }

        String audioOut = appendAudioMix(filter, audioLabels, dubAudio, musicAudio);

        cmd.addAll(List.of("-filter_complex", filter.toString(),
                "-map", "[" + videoOut + "]", "-map", "[" + audioOut + "]",
                "-c:v", targetSeconds != null ? "libx264" : "copy",
                "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", output.toString()));
        run(cmd);
    }

    /**
     * Brings a clip to {@code targetSeconds}: slowed down when it is shorter, trimmed when it is
     * longer, with the dubbed line and the music bed laid on at normal speed.
     *
     * <p>Slowing is what makes a cheaper, shorter generation usable: a 3s render played over 6s.
     * Played naively, the same frames are held twice as long and motion judders. With
     * {@code interpolate}, ffmpeg's motion-compensated interpolation ({@code minterpolate}, mci with
     * bidirectional motion estimation) synthesises the in-between frames, so the result plays at the
     * clip's own frame rate with smooth motion. It is CPU work, which is why it only ever runs on the
     * conform consumer, never on a request thread.
     *
     * <p>The picture's own audio is always dropped: speech slowed down is unusable, and the dub is
     * the line at its real speed. With neither dub nor music the clip carries silence, because the
     * film's concat needs an audio stream on every input.
     *
     * @param frameRate the rate to deliver at -- the clip's own, so the film's frame rate is unchanged
     */
    public void conform(Path clip, Path dubAudio, Path musicAudio, double targetSeconds, boolean interpolate,
                        double frameRate, Path output) {
        ClipProbe source = probe(clip);
        if (source.durationSeconds() == null || source.durationSeconds().signum() <= 0) {
            throw new ClipProcessingException("Could not measure the clip's length, so it cannot be conformed");
        }
        List<String> cmd = new java.util.ArrayList<>(List.of("ffmpeg", "-y", "-i", clip.toString()));
        List<String> audioLabels = addAudioInputs(cmd, dubAudio, musicAudio);
        StringBuilder filter = new StringBuilder("[0:v]")
                .append(conformVideoFilter(source.durationSeconds().doubleValue(), targetSeconds, interpolate, frameRate))
                .append("[v];");
        String audioOut = appendAudioMix(filter, audioLabels, dubAudio, musicAudio);
        cmd.addAll(List.of("-filter_complex", filter.toString(),
                "-map", "[v]", "-map", "[" + audioOut + "]",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac",
                "-t", String.format(Locale.ROOT, "%.3f", targetSeconds), output.toString()));
        run(cmd);
    }

    /**
     * The video half of {@link #conform}. Package-private and static so the choice of filter can be
     * tested without running ffmpeg.
     */
    static String conformVideoFilter(double sourceSeconds, double targetSeconds, boolean interpolate, double frameRate) {
        double rate = frameRate > 0 ? frameRate : 30;
        String fps = String.format(Locale.ROOT, "%.3f", rate);
        double factor = targetSeconds / sourceSeconds;
        if (factor < 0.999) {
            // Longer than planned (a model's minimum length, say): cut, never speed up -- sped-up
            // performance reads as wrong in a way a trimmed tail does not.
            return "trim=duration=" + String.format(Locale.ROOT, "%.3f", targetSeconds) + ",setpts=PTS-STARTPTS";
        }
        if (factor <= 1.001) {
            return "fps=" + fps;
        }
        String slowed = "setpts=" + String.format(Locale.ROOT, "%.6f", factor) + "*PTS";
        return interpolate
                ? slowed + ",minterpolate=fps=" + fps + ":mi_mode=mci:mc_mode=aobmc:me_mode=bidir:vsbmc=1"
                : slowed + ",fps=" + fps;
    }

    /** Adds the dub and music as inputs 1 and 2 (or a silent track when there is neither). */
    private static List<String> addAudioInputs(List<String> cmd, Path dubAudio, Path musicAudio) {
        List<String> audioLabels = new java.util.ArrayList<>();
        int nextInput = 1;
        if (dubAudio != null) {
            cmd.addAll(List.of("-i", dubAudio.toString()));
            audioLabels.add(nextInput++ + ":a");
        }
        if (musicAudio != null) {
            cmd.addAll(List.of("-i", musicAudio.toString()));
            audioLabels.add(nextInput++ + ":a");
        }
        if (audioLabels.isEmpty()) {
            cmd.addAll(List.of("-f", "lavfi", "-i", "anullsrc=channel_layout=stereo:sample_rate=48000"));
            audioLabels.add(nextInput + ":a");
        }
        return audioLabels;
    }

    /** Dub over music (music ducked to 0.25 under a dub, 0.6 alone), padded so -shortest ends at the picture. */
    private static String appendAudioMix(StringBuilder filter, List<String> audioLabels, Path dubAudio, Path musicAudio) {
        if (audioLabels.size() == 2) {
            // Dub first, music second -- the order addAudioInputs appended them.
            filter.append("[").append(audioLabels.get(0)).append("]apad[dub];")
                  .append("[").append(audioLabels.get(1)).append("]volume=0.25,apad[bed];")
                  .append("[dub][bed]amix=inputs=2:duration=longest:dropout_transition=0[a]");
        } else {
            double volume = musicAudio != null && dubAudio == null ? 0.6 : 1.0;
            filter.append("[").append(audioLabels.get(0)).append("]volume=")
                  .append(String.format(java.util.Locale.ROOT, "%.2f", volume)).append(",apad[a]");
        }
        return "a";
    }

    /**
     * Mixes sound under a finished film, keeping the film's own audio (dialogue, each shot's sound)
     * at full level on top: the project score and the creator's sound layers, each placed at its
     * start in the film with its own level and fades.
     *
     * <p>{@code normalize=0}: every input keeps the level it was given, instead of amix dividing all
     * of them by the input count -- which would make the dialogue quieter each time a layer is
     * added. {@code alimiter} then keeps the sum from clipping. {@code duration=first} ends the mix
     * with the film, so a score or a cue running past the last frame is cut, never the picture.
     *
     * <p>Video is stream-copied: the film is not re-encoded to change its sound.
     */
    public void mixUnderFilm(Path film, List<FilmAudioTrack> tracks, Path output) {
        List<String> command = new java.util.ArrayList<>(List.of("ffmpeg", "-y", "-i", film.toString()));
        for (FilmAudioTrack track : tracks) {
            command.add("-i");
            command.add(track.source());
        }
        command.addAll(List.of("-filter_complex", soundtrackFilter(tracks),
                "-map", "0:v:0", "-map", "[a]", "-c:v", "copy", "-c:a", "aac", output.toString()));
        run(command);
    }

    /** The filter graph for {@link #mixUnderFilm}: input 0 is the film, input n the n-th track. */
    static String soundtrackFilter(List<FilmAudioTrack> tracks) {
        StringBuilder graph = new StringBuilder("[0:a]aformat=sample_rates=48000:channel_layouts=stereo[f];");
        StringBuilder inputs = new StringBuilder("[f]");
        for (int index = 1; index <= tracks.size(); index++) {
            FilmAudioTrack track = tracks.get(index - 1);
            graph.append('[').append(index).append(":a]aformat=sample_rates=48000:channel_layouts=stereo")
                    .append(",volume=").append(track.volumeDb()).append("dB");
            if (track.fadeInMs() > 0) {
                graph.append(",afade=t=in:st=0:d=").append(seconds(track.fadeInMs()));
            }
            if (track.fadeOutMs() > 0 && track.durationSeconds() != null
                    && track.durationSeconds() * 1000 > track.fadeOutMs()) {
                long fadeStartMs = Math.round(track.durationSeconds() * 1000) - track.fadeOutMs();
                graph.append(",afade=t=out:st=").append(seconds(fadeStartMs)).append(":d=").append(seconds(track.fadeOutMs()));
            }
            if (track.startMs() > 0) {
                graph.append(",adelay=").append(track.startMs()).append(":all=1");
            }
            graph.append("[t").append(index).append("];");
            inputs.append("[t").append(index).append(']');
        }
        return graph.append(inputs).append("amix=inputs=").append(tracks.size() + 1)
                .append(":duration=first:dropout_transition=0:normalize=0,alimiter=limit=0.95[a]")
                .toString();
    }

    private static String seconds(long millis) {
        return java.math.BigDecimal.valueOf(millis, 3).stripTrailingZeros().toPlainString();
    }

    /** The picture untouched, carrying silence instead of whatever it decided to say. */
    /**
     * Burns the Dalaillama mark (company logo with www.dalaillama.in below it) into the top-right
     * corner of a film: {@code stampWidth} pixels wide, inset by 3% of the film's width. Video is re-encoded (an overlay can't be copied), audio
     * copied untouched. Two threads and a fast preset, because this can share the pod with a join.
     */
    public void stamp(String film, Path stamp, int stampWidth, int margin, Path output) {
        run(List.of("ffmpeg", "-y", "-i", film, "-i", stamp.toString(),
                "-filter_complex", stampFilter(stampWidth, margin),
                "-map", "[v]", "-map", "0:a?", "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                "-pix_fmt", "yuv420p", "-threads", "2", "-c:a", "copy", "-movflags", "+faststart",
                output.toString()));
    }

    /** About 18% of the width (never under 140px), inset 3%; both even for H.264. */
    static int[] stampGeometry(int filmWidth) {
        int width = Math.max(140, (int) Math.round(filmWidth * 0.18));
        int margin = Math.max(8, (int) Math.round(filmWidth * 0.03));
        return new int[]{width - (width % 2), margin - (margin % 2)};
    }

    static String stampFilter(int stampWidth, int margin) {
        return "[1:v]scale=" + stampWidth + ":-2:flags=lanczos[mark];[0:v][mark]overlay=main_w-overlay_w-" + margin
                + ":" + margin + ":format=auto[v]";
    }

    /**
     * A sound track {@code seconds} long holding only {@code tracks}, each at its place, silence
     * elsewhere -- a film's dialogue on its own, what lip-sync listens to. Same mix as
     * {@link #mixUnderFilm}, laid over silence instead of the film's own sound.
     */
    public void audioTrack(List<FilmAudioTrack> tracks, double seconds, Path output) {
        List<String> command = new java.util.ArrayList<>(List.of("ffmpeg", "-y", "-f", "lavfi", "-t", decimal(seconds),
                "-i", "anullsrc=channel_layout=stereo:sample_rate=48000"));
        for (FilmAudioTrack track : tracks) {
            command.add("-i");
            command.add(track.source());
        }
        command.addAll(List.of("-filter_complex", soundtrackFilter(tracks), "-map", "[a]", "-c:a", "pcm_s16le", output.toString()));
        run(command);
    }

    /** {@code seconds} of picture from {@code start}, re-encoded at the frame (no sound). */
    public void cutPicture(Path film, double start, double seconds, Path output) {
        run(List.of("ffmpeg", "-y", "-ss", decimal(start), "-i", film.toString(), "-t", decimal(seconds), "-an",
                "-c:v", "libx264", "-preset", "fast", "-crf", "16", "-pix_fmt", "yuv420p", "-movflags", "+faststart",
                output.toString()));
    }

    /** {@code seconds} of sound from {@code start}, as WAV. */
    public void cutAudio(Path audio, double start, double seconds, Path output) {
        run(List.of("ffmpeg", "-y", "-ss", decimal(start), "-i", audio.toString(), "-t", decimal(seconds),
                "-c:a", "pcm_s16le", output.toString()));
    }

    /** Where a recording has someone speaking: its stretches that are not silence, in seconds. */
    public List<double[]> speechSpans(Path audio, double totalSeconds) {
        String output = capture(List.of("ffmpeg", "-hide_banner", "-i", audio.toString(),
                "-af", "silencedetect=noise=-35dB:d=0.5", "-f", "null", "-"));
        return spansFromSilence(output, totalSeconds);
    }

    /** The sounding stretches between the silences ffmpeg's silencedetect reported. Pure. */
    static List<double[]> spansFromSilence(String output, double totalSeconds) {
        List<double[]> silences = new java.util.ArrayList<>();
        Double silenceStart = null;
        for (String line : output == null ? List.<String>of() : output.lines().toList()) {
            java.util.regex.Matcher start = java.util.regex.Pattern.compile("silence_start: (-?[0-9.]+)").matcher(line);
            java.util.regex.Matcher end = java.util.regex.Pattern.compile("silence_end: ([0-9.]+)").matcher(line);
            if (start.find()) {
                silenceStart = Math.max(0, Double.parseDouble(start.group(1)));
            } else if (end.find() && silenceStart != null) {
                silences.add(new double[]{silenceStart, Double.parseDouble(end.group(1))});
                silenceStart = null;
            }
        }
        if (silenceStart != null) {
            silences.add(new double[]{silenceStart, totalSeconds});
        }
        List<double[]> spans = new java.util.ArrayList<>();
        double cursor = 0;
        for (double[] silence : silences) {
            if (silence[0] - cursor > 0.05) spans.add(new double[]{cursor, silence[0]});
            cursor = Math.max(cursor, silence[1]);
        }
        if (totalSeconds - cursor > 0.05) spans.add(new double[]{cursor, totalSeconds});
        return spans;
    }

    /** A stretch of the film [start, end) to be replaced by {@code clip}'s picture. */
    public record SplicedSpan(double start, double end, Path clip) {
    }

    /**
     * The film with each span's picture replaced by its clip -- lip-synced parts put back -- and the
     * film's own sound kept. Each clip is fitted to its span exactly (held on its last frame if
     * short, cut if long) at the film's size and frame rate, so nothing after it moves.
     */
    public void splice(Path film, List<SplicedSpan> spans, double filmSeconds, int width, int height, double frameRate,
                       Path output) {
        List<String> command = new java.util.ArrayList<>(List.of("ffmpeg", "-y", "-i", film.toString()));
        for (SplicedSpan span : spans) {
            command.add("-i");
            command.add(span.clip().toString());
        }
        command.addAll(List.of("-filter_complex", spliceFilter(spans.stream().map(s -> new double[]{s.start(), s.end()}).toList(),
                        filmSeconds, width, height, frameRate),
                "-map", "[v]", "-map", "0:a?", "-c:v", "libx264", "-preset", "fast", "-crf", "18", "-pix_fmt", "yuv420p",
                "-c:a", "copy", "-movflags", "+faststart", output.toString()));
        run(command);
    }

    /** The filter graph for {@link #splice}: input 0 is the film, input n the n-th span's clip. */
    static String spliceFilter(List<double[]> spans, double filmSeconds, int width, int height, double frameRate) {
        String fps = decimal(frameRate > 0 ? frameRate : 30);
        String shape = "scale=" + width + ":" + height + ",setsar=1,fps=" + fps;
        List<double[]> originals = new java.util.ArrayList<>();
        double cursor = 0;
        for (double[] span : spans) {
            if (span[0] - cursor > 0.001) originals.add(new double[]{cursor, span[0]});
            cursor = span[1];
        }
        if (filmSeconds - cursor > 0.001) originals.add(new double[]{cursor, filmSeconds});

        StringBuilder graph = new StringBuilder("[0:v]split=").append(Math.max(1, originals.size()));
        for (int i = 0; i < Math.max(1, originals.size()); i++) graph.append("[o").append(i).append(']');
        graph.append(';');
        StringBuilder order = new StringBuilder();
        int piece = 0;
        int original = 0;
        cursor = 0;
        for (int index = 0; index < spans.size(); index++) {
            double[] span = spans.get(index);
            if (span[0] - cursor > 0.001) {
                graph.append("[o").append(original++).append("]trim=start=").append(decimal(cursor)).append(":end=").append(decimal(span[0]))
                        .append(",setpts=PTS-STARTPTS,").append(shape).append("[p").append(piece).append("];");
                order.append("[p").append(piece++).append(']');
            }
            String seconds = decimal(span[1] - span[0]);
            graph.append('[').append(index + 1).append(":v]").append(shape)
                    .append(",tpad=stop_mode=clone:stop_duration=").append(seconds)
                    .append(",trim=duration=").append(seconds).append(",setpts=PTS-STARTPTS[p").append(piece).append("];");
            order.append("[p").append(piece++).append(']');
            cursor = span[1];
        }
        if (filmSeconds - cursor > 0.001) {
            graph.append("[o").append(original).append("]trim=start=").append(decimal(cursor))
                    .append(",setpts=PTS-STARTPTS,").append(shape).append("[p").append(piece).append("];");
            order.append("[p").append(piece++).append(']');
        } else if (originals.isEmpty()) {
            graph.append("[o0]nullsink;");
        }
        return graph.append(order).append("concat=n=").append(piece).append(":v=1:a=0[v]").toString();
    }

    /** The clip enlarged to exactly {@code width}x{@code height} (both even), sound copied as it is. */
    public void scaleTo(Path clip, int width, int height, Path output) {
        run(List.of("ffmpeg", "-y", "-i", clip.toString(),
                "-vf", "scale=" + width + ":" + height + ":flags=lanczos",
                "-c:v", "libx264", "-preset", "fast", "-crf", "16", "-pix_fmt", "yuv420p",
                "-c:a", "copy", "-movflags", "+faststart", output.toString()));
    }

    public void stripAudio(Path clip, Path output) {
        run(List.of("ffmpeg", "-y", "-i", clip.toString(),
                "-f", "lavfi", "-i", "anullsrc=channel_layout=stereo:sample_rate=48000",
                "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac",
                "-shortest", output.toString()));
    }

    /**
     * What a concat needs to know about one input, and nothing else.
     *
     * <p>Equality across every input is exactly the condition for joining by stream copy. Geometry
     * is only one of five: two clips at the same resolution still cannot be copied together if they
     * differ in codec, pixel format, frame rate, or audio -- and a silent shot among thirteen with
     * sound breaks a copy join outright, which is why {@code audio} being absent is recorded rather
     * than ignored.
     */
    record ConcatInput(String videoCodec, String pixelFormat, String frameRate, int width, int height,
                       String audioCodec, String sampleRate, String channels) {
    }

    /**
     * Reads the handful of stream properties a copy-join depends on. Over http this pulls headers,
     * not the clip.
     *
     * <p>Two targeted probes rather than one combined one, because ffprobe emits {@code codec_name}
     * BEFORE {@code codec_type}:
     *
     * <pre>
     *   codec_name=h264
     *   codec_type=video
     *   ...
     *   codec_name=aac
     *   codec_type=audio
     * </pre>
     *
     * <p>Reading that as one stream means every {@code codec_name} is attributed to the type of the
     * PREVIOUS stream -- the video codec comes out "aac", the audio codec comes out null, and the
     * audio stream's {@code r_frame_rate=0/0} overwrites the video's real frame rate. It cost a film
     * its sound: a null audio codec makes every shot look silent, so each one was normalised against
     * generated silence and its real dialogue dropped. {@code -select_streams} removes the ambiguity
     * rather than depending on field order.
     */
    ConcatInput probeConcatInput(String input) {
        String video = capture(List.of("ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "stream=codec_name,width,height,pix_fmt,r_frame_rate",
                "-of", "default=noprint_wrappers=1", input));
        String audio = capture(List.of("ffprobe", "-v", "error", "-select_streams", "a:0",
                "-show_entries", "stream=codec_name,sample_rate,channels",
                "-of", "default=noprint_wrappers=1", input));
        return new ConcatInput(
                streamValue(video, "codec_name"),
                streamValue(video, "pix_fmt"),
                streamValue(video, "r_frame_rate"),
                parseIntOrZero(streamValue(video, "width")),
                parseIntOrZero(streamValue(video, "height")),
                streamValue(audio, "codec_name"),
                streamValue(audio, "sample_rate"),
                streamValue(audio, "channels"));
    }

    /**
     * How long each stream of a shot actually runs.
     *
     * <p>Kept apart from {@link ConcatInput} on purpose: that record's equality IS the copy-join
     * test, and durations differ between shots by nature, so folding them in would mean no two shots
     * ever matched.
     *
     * @param videoSeconds the picture, or 0 when it could not be read
     * @param audioSeconds the track, or 0 when there is none
     */
    record ShotDurations(double videoSeconds, double audioSeconds) {

        /** How much longer the line runs than the picture it was planned for. */
        double audioOverhangSeconds() {
            return audioSeconds > videoSeconds ? audioSeconds - videoSeconds : 0;
        }
    }

    ShotDurations probeDurations(String input) {
        return new ShotDurations(streamSeconds(input, "v:0"), streamSeconds(input, "a:0"));
    }

    private double streamSeconds(String input, String stream) {
        String out = capture(List.of("ffprobe", "-v", "error", "-select_streams", stream,
                "-show_entries", "stream=duration", "-of", "default=noprint_wrappers=1", input));
        String value = streamValue(out, "duration");
        if (value == null) {
            return 0;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** One {@code key=value} out of an ffprobe block, or null when the stream did not exist. */
    static String streamValue(String probeOutput, String key) {
        if (probeOutput == null) {
            return null;
        }
        for (String line : probeOutput.split("\\R")) {
            int eq = line.indexOf('=');
            if (eq > 0 && line.substring(0, eq).trim().equals(key)) {
                String value = line.substring(eq + 1).trim();
                return value.isEmpty() || "N/A".equals(value) ? null : value;
            }
        }
        return null;
    }

    private static int parseIntOrZero(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /**
     * Whether these inputs can simply be stapled together.
     *
     * <p>Every property has to match, and the result has to already be the size the film wants --
     * a copy join cannot resize, so uniform inputs at the wrong geometry still have to be encoded.
     */
    static boolean canCopyJoin(List<ConcatInput> inputs, int width, int height) {
        if (inputs.isEmpty()) {
            return false;
        }
        ConcatInput first = inputs.get(0);
        if (first.videoCodec() == null || first.width() != width || first.height() != height) {
            return false;
        }
        // A project where NO shot has sound is internally consistent, so it would otherwise copy
        // cleanly -- straight into a film with no audio stream at all. Silence is a track, not an
        // absent one: a film with no track is what the clip pipeline already refuses to let a cut
        // become, and it fails far from its cause. Shots without audio are normal here, so this is
        // a real case and not a hypothetical. The long path gives it real silence.
        if (first.audioCodec() == null) {
            return false;
        }
        return inputs.stream().allMatch(first::equals);
    }

    /**
     * Joins clips in order into one film, at one size.
     *
     * <p>Copied when it can be and encoded when it must be, decided per join by probing the inputs.
     * A copy join cannot resize or convert, so it is available only when every shot already agrees
     * on codec, pixel format, frame rate, geometry and audio -- which is a question about the models
     * that produced them, and therefore a question to measure rather than to answer in advance.
     *
     * <p>When it is not available, each shot is normalised ON ITS OWN and the results are copied
     * together -- never one filter_complex over every input at once, whose memory grows with the
     * length of the film. Scaled and PADDED to the target, padded rather than cropped, because
     * losing the edge of a frame to make a join work is not a trade anyone asked for.
     *
     * @return how long each shot runs in the joined film, in order -- what anything placed on the
     *         film's clock afterwards (blended joins, captions) needs to know
     */
    public List<Double> concat(List<String> clips, int width, int height, Path output) {
        if (clips.isEmpty()) {
            throw new ClipProcessingException("There are no shots to join");
        }
        // Encoding is a consequence of having to change the pixels, not a decision taken on its own.
        // When every shot already agrees on codec, pixel format, frame rate, geometry and audio,
        // nothing needs changing and the shots can simply be stapled together: seconds instead of
        // minutes, no quality lost to a second generation, and -- because nothing is decoded -- none
        // of the memory that holding thirteen decoders open costs.
        //
        // Measured rather than assumed, per join. Clips come from different models, and which model
        // produced a shot is not something this service knows or should have to track.
        List<ConcatInput> inputs = clips.stream().map(this::probeConcatInput).toList();
        if (canCopyJoin(inputs, width, height)) {
            log.info("Joining {} shots by stream copy -- every input already matches", clips.size());
            copyJoin(clips, output);
            return clips.stream().map(clip -> streamSeconds(clip, "v:0")).toList();
        }
        log.info("Joining {} shots the long way -- inputs differ: {}", clips.size(), describeDifference(inputs));
        List<String> normalised = normaliseThenCopyJoin(clips, inputs, width, height, output);
        return normalised.stream().map(clip -> streamSeconds(clip, "v:0")).toList();
    }

    /**
     * The path for shots that do not already match: make them match, one at a time, then copy.
     *
     * <p>Deliberately NOT one filter_complex across every input. That form opens a decoder and frame
     * buffers for all thirteen shots at once, so its memory grows with the length of the film -- a
     * thirty-shot project needs roughly twice a thirteen-shot one, in a container sized for neither.
     * Here each shot is normalised on its own and released before the next is opened, so the cost is
     * one decode plus one encode no matter how long the film is.
     *
     * <p>It is not slower for being sequential. Every frame is encoded exactly once either way; the
     * only thing traded for the bounded memory is temp disk, which is cheap and written in order.
     *
     * <p>Not pairwise either -- joining two at a time and carrying the result forward would re-encode
     * the accumulator once per shot, so the first shot would be encoded twelve times and wear twelve
     * generations of loss.
     *
     * <p>A plain loop on the consumer thread, no executor: one film is joined at a time by design
     * (see the listener concurrency note in application.yml), so there is nothing to schedule.
     */
    private List<String> normaliseThenCopyJoin(List<String> clips, List<ConcatInput> inputs,
                                       int width, int height, Path output) {
        Path workDir = output.getParent();
        List<String> normalised = new ArrayList<>(clips.size());
        for (int i = 0; i < clips.size(); i++) {
            Path target = workDir.resolve("norm-%03d.mp4".formatted(i + 1));
            normaliseOne(clips.get(i), inputs.get(i), probeDurations(clips.get(i)), width, height, target);
            normalised.add(target.toString());
            log.debug("Normalised shot {}/{}", i + 1, clips.size());
        }
        copyJoin(normalised, output);
        return normalised;
    }

    /**
     * One shot, brought to the profile every other shot is being brought to.
     *
     * <p>Frame rate is forced, not merely carried through: two clips can agree on codec, geometry and
     * pixel format and still refuse to copy-join because one is 24fps and the other 30. Audio is
     * forced to exist for the same reason -- a silent shot among thirteen with sound breaks the join
     * outright, so silence is added as a real track rather than left absent.
     */
    private void normaliseOne(String clip, ConcatInput input, ShotDurations durations,
                              int width, int height, Path output) {
        run(buildNormaliseCommand(clip, input, durations, width, height, output));
    }

    /** Split out so the command can be asserted without running ffmpeg. */
    List<String> buildNormaliseCommand(String clip, ConcatInput input, ShotDurations durations,
                                       int width, int height, Path output) {
        List<String> command = new ArrayList<>(List.of("ffmpeg", "-y"));
        command.addAll(reconnectOptionsFor(clip));
        command.addAll(List.of("-i", clip));
        boolean hasAudio = input.audioCodec() != null;
        if (!hasAudio) {
            command.addAll(List.of("-f", "lavfi", "-i",
                    "anullsrc=channel_layout=stereo:sample_rate=48000"));
        }
        String size = width + ":" + height;
        String videoFilter = "scale=" + size + ":force_original_aspect_ratio=decrease,"
                + "pad=" + size + ":(ow-iw)/2:(oh-ih)/2,setsar=1";
        // When the line runs past the picture, HOLD THE PICTURE -- never cut the line.
        //
        // These streams are routinely uneven: a dubbed take is as long as the words take to say,
        // not as long as the shot was planned for. Making them equal by padding audio and cutting
        // at the picture does equalise them, and it does it by deleting the end of every sentence.
        // That is the trade video-generation-service already refuses by default -- its dialogueFit
        // EXTEND "gives the shot the seconds the line needs, so nothing is cut" -- and the same
        // answer belongs here.
        //
        // tpad clones the last frame for the overhang, so the shot holds on its final image while
        // the line finishes. Nothing spoken is lost and the two streams still end together, which
        // is what stops the join drifting.
        double overhang = durations.audioOverhangSeconds();
        if (overhang > 0.02) {
            videoFilter += ",tpad=stop_mode=clone:stop_duration=" + String.format(Locale.ROOT, "%.3f", overhang);
        }
        command.addAll(List.of("-vf", videoFilter));
        if (hasAudio) {
            // aresample puts the track on a common time base, and apad runs it on as silence so
            // -shortest below can cut it at the picture. Both are in this class's own rules and
            // dropping them cost a film its sync: a shot whose audio is 365ms longer than its
            // picture makes the concat offset the NEXT shot by the audio, so sound runs further
            // ahead of picture with every join -- measured at 25.825s of video against 26.211s of
            // audio over six shots, and worse over thirteen.
            command.addAll(List.of("-af", "aresample=async=1:first_pts=0,apad"));
        }
        command.addAll(List.of(
                "-map", "0:v:0",
                "-map", hasAudio ? "0:a:0" : "1:a:0",
                "-r", String.valueOf(joinFrameRate),
                "-fps_mode", "cfr",
                "-c:v", "libx264", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-ar", "48000", "-ac", "2",
                // Always. Padded audio and anullsrc both run for ever otherwise, and a shot whose
                // streams are not the same length is what accumulates into the drift above.
                "-shortest"));
        command.add(output.toString());
        return command;
    }

    /** Decoder and encoder threads. ffmpeg otherwise starts one per core of the NODE (8 on the box),
     * each holding frames, whatever the pod's memory limit -- part of what OOM-killed blended films. */
    private static final String DECODE_THREADS = "2";
    private static final String ENCODE_THREADS = "4";

    /**
     * Blends every join and burns in captions. Either part may be absent.
     *
     * <p>A blend overlaps the end of one shot with the start of the next, picture AND sound --
     * {@code xfade} and {@code acrossfade} take the same frames out of each join, so the two
     * streams stay the same length and the soundtrack laid under afterwards stays in sync.
     *
     * <p>Blended films are rendered piece by piece ({@link FinishPiece}) and the pieces joined in one
     * final encode that also burns in the captions, so memory does not grow with the film. A join
     * whose effect ffmpeg cannot render is cut at its middle instead -- same length, so nothing after
     * it moves -- rather than failing the film.
     */
    public void finish(Path joined, ShotTimeline timeline, FilmTransition transition, Path captions, Path output) {
        if (!timeline.blends()) {
            run(buildFinishCommand(joined, timeline, transition, captions, output));
            return;
        }
        blend(joined, timeline, transition.xfade(), captions, output);
    }

    /** The blended finish with any {@code xfade} effect by name. Package-private for tests. */
    void blend(Path joined, ShotTimeline timeline, String xfade, Path captions, Path output) {
        Path dir = output.toAbsolutePath().getParent();
        List<FinishPiece> plan = FinishPiece.plan(timeline, joinFrameRate);
        List<Path> pieces = new ArrayList<>(plan.size());
        Path list = dir.resolve("pieces.txt");
        try {
            for (int i = 0; i < plan.size(); i++) {
                Path piece = dir.resolve(String.format(Locale.ROOT, "piece-%03d.mov", i));
                renderPiece(joined, plan.get(i), xfade, piece);
                pieces.add(piece);
            }
            Files.write(list, pieces.stream().map(piece -> "file '" + piece.getFileName() + "'").toList(),
                    StandardCharsets.UTF_8);
            run(buildJoinPiecesCommand(list, captions, output));
        } catch (java.io.IOException ex) {
            throw new ClipProcessingException("Could not list the film's pieces", ex);
        } finally {
            pieces.forEach(this::deleteQuietly);
            deleteQuietly(list);
        }
    }

    private void renderPiece(Path joined, FinishPiece piece, String xfade, Path output) {
        if (!piece.join()) {
            run(buildPieceCommand(joined, piece, null, output));
            return;
        }
        try {
            run(buildPieceCommand(joined, piece, xfade, output));
        } catch (ClipProcessingException ex) {
            log.warn("Transition {} failed at frame {}; cutting there instead: {}", xfade, piece.nextStartFrame(),
                    ex.getMessage());
            run(buildPieceCommand(joined, piece, null, output));
        }
    }

    /** Captions alone: one input, the sound copied. Split out so it can be asserted without ffmpeg. */
    List<String> buildFinishCommand(Path joined, ShotTimeline timeline, FilmTransition transition, Path captions,
                                    Path output) {
        List<String> command = new ArrayList<>(List.of("ffmpeg", "-y", "-threads", DECODE_THREADS, "-i", joined.toString()));
        if (captions != null) {
            command.addAll(List.of("-vf", "subtitles=filename='" + filterPath(captions) + "'"));
        }
        command.addAll(List.of("-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "18", "-threads", ENCODE_THREADS,
                "-c:a", "copy"));
        command.addAll(List.of("-movflags", "+faststart", output.toString()));
        return command;
    }

    /**
     * One piece, exactly {@code piece.frames()} long in picture and sound. A body reads one stretch;
     * a join reads the outgoing tail and the incoming head and blends them with {@code xfade}, or
     * -- {@code xfade} null -- cuts from one to the other halfway. Near-lossless: the final encode is
     * the generation that counts.
     */
    List<String> buildPieceCommand(Path joined, FinishPiece piece, String xfade, Path output) {
        List<String> command = new ArrayList<>(List.of("ffmpeg", "-y"));
        StringBuilder graph = new StringBuilder();
        int frames = piece.frames();
        command.addAll(segmentInput(joined, piece.startFrame(), frames));
        graph.append(segment(0, piece.startFrame(), frames));
        if (!piece.join()) {
            graph.append("[s0v]null[pv];[s0a]anull[pa];");
        } else {
            command.addAll(segmentInput(joined, piece.nextStartFrame(), frames));
            graph.append(segment(1, piece.nextStartFrame(), frames));
            if (xfade != null) {
                String seconds = decimal((double) frames / joinFrameRate);
                graph.append("[s0v][s1v]xfade=transition=").append(xfade).append(":duration=").append(seconds)
                        .append(":offset=0[pv];[s0a][s1a]acrossfade=d=").append(seconds).append("[pa];");
            } else {
                int half = frames / 2;
                String at = decimal((double) half / joinFrameRate);
                graph.append("[s0v]trim=end_frame=").append(half).append("[cv0];")
                        .append("[s1v]trim=start_frame=").append(half).append(",setpts=PTS-STARTPTS[cv1];")
                        .append("[s0a]atrim=end=").append(at).append("[ca0];")
                        .append("[s1a]atrim=start=").append(at).append(",asetpts=PTS-STARTPTS[ca1];")
                        .append("[cv0][ca0][cv1][ca1]concat=n=2:v=1:a=1[pv][pa];");
            }
        }
        // Exactly the planned length, whatever the effect did at its edges.
        graph.append("[pv]tpad=stop_mode=clone:stop_duration=1,trim=end_frame=").append(frames)
                .append(",setpts=PTS-STARTPTS,fps=").append(joinFrameRate).append("[v];")
                .append("[pa]apad,atrim=end=").append(decimal((double) frames / joinFrameRate))
                .append(",asetpts=PTS-STARTPTS[a]");
        command.addAll(List.of("-filter_complex", graph.toString(), "-map", "[v]", "-map", "[a]",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "10", "-pix_fmt", "yuv420p",
                "-threads", DECODE_THREADS, "-c:a", "pcm_s16le", "-ar", "48000", "-ac", "2",
                // One time base for every piece: the concat demuxer assumes it, and a cut piece
                // otherwise comes out on another and stretches the film to minutes.
                "-video_track_timescale", "15360", output.toString()));
        return command;
    }

    /** Reads from a second before the stretch (a clean seek), and no further than it needs. */
    private List<String> segmentInput(Path joined, int startFrame, int frames) {
        int seekFrame = Math.max(0, startFrame - joinFrameRate);
        return List.of("-threads", DECODE_THREADS, "-ss", decimal((double) seekFrame / joinFrameRate),
                "-t", decimal((double) (startFrame - seekFrame + frames + joinFrameRate) / joinFrameRate),
                "-i", joined.toString());
    }

    /** Input n's frames {@code [startFrame, startFrame + frames)} as [sNv] and [sNa], on the join
     * frame rate's grid so a frame count is exact. */
    private String segment(int input, int startFrame, int frames) {
        int skip = startFrame - Math.max(0, startFrame - joinFrameRate);
        String from = decimal((double) skip / joinFrameRate);
        String to = decimal((double) (skip + frames) / joinFrameRate);
        return "[" + input + ":v]setpts=PTS-STARTPTS,fps=" + joinFrameRate + ":start_time=0,"
                + "tpad=stop_mode=clone:stop_duration=2,trim=start_frame=" + skip + ":end_frame=" + (skip + frames)
                // trim drops the frame rate, and xfade refuses a stream without one.
                + ",setpts=PTS-STARTPTS,fps=" + joinFrameRate + "[s" + input + "v];"
                + "[" + input + ":a]aresample=48000,aformat=sample_rates=48000:channel_layouts=stereo,"
                + "asetpts=PTS-STARTPTS,apad,atrim=start=" + from + ":end=" + to + ",asetpts=PTS-STARTPTS[s" + input + "a];";
    }

    /** The pieces, in order, as one film: one decoder, the captions burned in, the final encode. */
    List<String> buildJoinPiecesCommand(Path list, Path captions, Path output) {
        List<String> command = new ArrayList<>(List.of("ffmpeg", "-y", "-threads", DECODE_THREADS,
                "-f", "concat", "-safe", "0", "-i", list.toString()));
        if (captions != null) {
            command.addAll(List.of("-vf", "subtitles=filename='" + filterPath(captions) + "'"));
        }
        command.addAll(List.of("-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "18", "-threads", ENCODE_THREADS,
                "-c:a", "aac", "-ar", "48000", "-ac", "2", "-movflags", "+faststart", output.toString()));
        return command;
    }

    /**
     * An invitation card's video from its recorded frames ({@code concat}, an ffconcat list with
     * each frame's own duration): 30 fps at 720 x 1280, the couple's captions burnt in when there
     * are any, and the card's song under it -- looped if short, faded in and out -- or a silent
     * track (WhatsApp is happier with one). Exactly {@code seconds} long.
     */
    public void cardVideo(Path concat, Path captions, String musicUrl, double seconds, Path output) {
        List<String> command = new ArrayList<>(List.of("ffmpeg", "-y", "-v", "error",
                "-f", "concat", "-safe", "0", "-i", concat.toString()));
        if (musicUrl != null && !musicUrl.isBlank()) {
            command.addAll(List.of("-stream_loop", "-1", "-i", musicUrl));
        } else {
            command.addAll(List.of("-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo"));
        }
        String picture = "fps=30,scale=720:1280:flags=lanczos,setsar=1"
                + (captions == null ? "" : ",subtitles=filename='" + filterPath(captions) + "'");
        String fadeOutAt = String.format(java.util.Locale.ROOT, "%.2f", Math.max(0, seconds - 2.5));
        String sound = musicUrl != null && !musicUrl.isBlank()
                ? "afade=t=in:d=1,afade=t=out:st=" + fadeOutAt + ":d=2.5,volume=0.85" : "anull";
        command.addAll(List.of("-filter_complex", "[0:v]" + picture + "[v];[1:a]" + sound + "[a]",
                "-map", "[v]", "-map", "[a]", "-t", String.format(java.util.Locale.ROOT, "%.3f", seconds),
                // crf 26: a ~30 s card stays well under WhatsApp's 16 MB; the text stays crisp.
                "-c:v", "libx264", "-preset", "medium", "-crf", "26", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", output.toString()));
        run(command);
    }

    /** A path as a filter argument: forward slashes, and the drive colon escaped so the filter
     * parser does not read it as the next option. */
    static String filterPath(Path path) {
        return path.toString().replace('\\', '/').replace(":", "\\:").replace("'", "\\'");
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    /** http options, which ffmpeg rejects outright on a local path. */
    private static List<String> reconnectOptionsFor(String input) {
        if (!input.startsWith("http://") && !input.startsWith("https://")) {
            return List.of();
        }
        return List.of("-reconnect", "1", "-reconnect_streamed", "1",
                "-reconnect_on_network_error", "1", "-reconnect_delay_max", "10");
    }

    /** Why the fast path was not available, for the operator wondering where the minutes went. */
    private static String describeDifference(List<ConcatInput> inputs) {
        ConcatInput first = inputs.get(0);
        return inputs.stream().filter(input -> !first.equals(input)).findFirst()
                .map(other -> "%s vs %s".formatted(first, other))
                .orElse("geometry is not the film's target size");
    }

    /**
     * The fast path: no decode, no encode, just one container from many.
     *
     * <p>The concat DEMUXER, not the filter. It reads a list of inputs and copies their packets
     * through, which is only valid because every input was just checked to be identical.
     */
    private void copyJoin(List<String> clips, Path output) {
        Path listFile = output.getParent().resolve("inputs.txt");
        StringBuilder list = new StringBuilder();
        for (String clip : clips) {
            list.append("file '").append(clip).append("'").append(System.lineSeparator());
        }
        try {
            Files.writeString(listFile, list.toString(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new ClipProcessingException("Could not write the join list", ex);
        }
        run(List.of("ffmpeg", "-y",
                // The list holds signed https URLs, so the demuxer has to be allowed to open them;
                // -safe 0 because those paths are not the "safe" relative filenames it wants.
                "-protocol_whitelist", "file,http,https,tcp,tls,crypto",
                "-safe", "0",
                "-f", "concat", "-i", listFile.toString(),
                "-c", "copy", "-movflags", "+faststart", output.toString()));
    }

    /**
     * One frame of {@code clip} as a JPEG: the first, or the last.
     *
     * <p>The last frame is read by seeking to one second before the end and letting {@code -update}
     * overwrite the output with every frame decoded from there, so what remains is the final frame
     * the decoder produced -- the one the clip really ends on, not one computed from a duration
     * that may be rounded.
     */
    public void extractFrame(Path clip, boolean last, Path output) {
        List<String> command = new java.util.ArrayList<>(List.of("ffmpeg", "-y"));
        if (last) {
            command.addAll(List.of("-sseof", "-1"));
        }
        command.addAll(List.of("-i", clip.toString(), "-map", "0:v:0"));
        command.addAll(last ? List.of("-update", "1", "-q:v", "2") : List.of("-frames:v", "1", "-q:v", "2"));
        command.add(output.toString());
        run(command);
        if (!Files.exists(output)) {
            throw new ClipProcessingException("ffmpeg produced no frame for " + clip.getFileName());
        }
    }

    /**
     * The clip as JPEG frames in {@code directory}, in order: {@code sampleFps} per second, or every
     * frame when it is null. Returns the files sorted by frame order.
     */
    public List<Path> extractFrames(Path clip, Integer sampleFps, Path directory) {
        List<String> command = new java.util.ArrayList<>(List.of("ffmpeg", "-y", "-i", clip.toString(), "-map", "0:v:0"));
        if (sampleFps != null) {
            command.addAll(List.of("-vf", "fps=" + sampleFps));
        } else {
            command.addAll(List.of("-vsync", "0"));
        }
        command.addAll(List.of("-q:v", "2", directory.resolve("frame_%05d.jpg").toString()));
        run(command);
        try (var files = Files.list(directory)) {
            return files.filter(path -> path.getFileName().toString().startsWith("frame_")).sorted().toList();
        } catch (Exception ex) {
            throw new ClipProcessingException("Could not read the extracted frames", ex);
        }
    }

    /** The clip's native frame rate, or 0 when ffprobe cannot say. */
    public double frameRate(Path clip) {
        String output = capture(List.of("ffprobe", "-v", "error", "-select_streams", "v:0",
                "-show_entries", "stream=r_frame_rate", "-of", "default=noprint_wrappers=1:nokey=1", clip.toString()));
        return parseFrameRate(output.lines().findFirst().orElse("").trim());
    }

    /** "30000/1001" -> 29.97; anything unreadable -> 0. */
    static double parseFrameRate(String value) {
        try {
            String[] parts = value.split("/");
            double rate = parts.length == 2
                    ? Double.parseDouble(parts[0]) / Double.parseDouble(parts[1])
                    : Double.parseDouble(value);
            return Double.isFinite(rate) && rate > 0 ? rate : 0;
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    /**
     * What the file actually is, measured.
     *
     * <p>Never throws for an unreadable file: an unplayable probe is an answer, and the caller
     * decides what to do about it. Every cut is probed before it is stored, because a file with no
     * picture in it used to be uploaded and promoted exactly like a good one -- which is how a
     * finished shot came back with no video at all.
     */
    public ClipProbe probe(Path file) {
        String streams = capture(List.of("ffprobe", "-v", "error",
                "-show_entries", "stream=codec_type,width,height",
                "-of", "default=noprint_wrappers=1", file.toString()));
        String duration = capture(List.of("ffprobe", "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=noprint_wrappers=1:nokey=1", file.toString()));
        boolean hasVideo = streams.contains("codec_type=video");
        boolean hasAudio = streams.contains("codec_type=audio");
        BigDecimal seconds = null;
        try {
            double parsed = Double.parseDouble(duration.lines().findFirst().orElse("-1").trim());
            if (parsed > 0) {
                seconds = BigDecimal.valueOf(Math.round(parsed * 1000) / 1000.0);
            }
        } catch (NumberFormatException ignored) {
            // Not a video, or not one ffprobe can read. hasVideo already says so.
        }
        return new ClipProbe(hasVideo, hasAudio, seconds, firstInt(streams, "width="), firstInt(streams, "height="));
    }

    private static Integer firstInt(String output, String key) {
        return output.lines()
                .filter(line -> line.startsWith(key))
                .map(line -> line.substring(key.length()).trim())
                .map(value -> {
                    try {
                        return Integer.valueOf(value);
                    } catch (NumberFormatException ex) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /** A scratch directory for one operation, deleted whatever happens. */
    public Path createWorkDir(String label) {
        try {
            return Files.createTempDirectory("clip-" + label + "-");
        } catch (Exception ex) {
            throw new ClipProcessingException("Could not create a working directory", ex);
        }
    }

    public void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (var paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                    // Scratch space; a leftover file is not worth failing a finished cut over.
                }
            });
        } catch (Exception ignored) {
            // As above.
        }
    }

    private String capture(List<String> command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output;
            try (var in = process.getInputStream()) {
                output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            process.waitFor(60, TimeUnit.SECONDS);
            return output;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return "";
        } catch (Exception ex) {
            return "";
        }
    }

    private void run(List<String> command) {
        log.debug("ffmpeg {}", String.join(" ", command));
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output;
            try (var in = process.getInputStream()) {
                output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new ClipProcessingException("ffmpeg timed out after " + timeoutSeconds + "s");
            }
            if (process.exitValue() != 0) {
                log.warn("ffmpeg failed exit={} command={} output={}",
                        process.exitValue(), String.join(" ", command), output);
                throw new ClipProcessingException("ffmpeg failed: " + reason(output));
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ClipProcessingException("Interrupted while running ffmpeg");
        } catch (ClipProcessingException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ClipProcessingException("Could not run ffmpeg: " + ex.getMessage(), ex);
        }
    }

    /** The lines that name a failure, for a message a creator reads. */
    private static String reason(String output) {
        List<String> notable = output.lines()
                .map(String::strip)
                .filter(line -> !line.isBlank())
                .filter(line -> {
                    String lower = line.toLowerCase(Locale.ROOT);
                    return lower.contains("error") || lower.contains("invalid")
                            || lower.contains("no such") || lower.contains("unable")
                            || lower.contains("could not") || lower.contains("not supported");
                })
                .distinct()
                .limit(4)
                .toList();
        if (!notable.isEmpty()) {
            return String.join("; ", notable);
        }
        return output.lines().map(String::strip).filter(line -> !line.isBlank())
                .reduce((a, b) -> b).orElse("no output");
    }
}
