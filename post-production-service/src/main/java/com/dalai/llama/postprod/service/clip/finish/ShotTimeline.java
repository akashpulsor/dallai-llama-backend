package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Where every shot sits in the finished film once its joins are blended.
 *
 * <p>A blend overlaps the end of one shot with the start of the next, so each join takes
 * {@code blendSeconds} out of the film: shot {@code i} starts at the sum of the shots before it,
 * less {@code i} blends.
 *
 * <p>The blend is capped at a third of the shortest shot. A 0.8s dissolve into a 1.5s insert would
 * leave the insert on screen alone for almost nothing, so a requested length that does not fit is
 * shortened, and one too short to read as a dissolve becomes a straight cut.
 */
public final class ShotTimeline {

    static final double MIN_BLEND_SECONDS = 0.12;
    /** post-production.ffmpeg.join-frame-rate: every shot is joined at this rate. */
    static final int FRAME_RATE = 30;

    private final List<JoinedShot> shots;
    private final double blendSeconds;

    public ShotTimeline(List<JoinedShot> shots, double requestedBlendSeconds) {
        this.shots = List.copyOf(shots);
        this.blendSeconds = fittedBlend(this.shots, requestedBlendSeconds);
    }

    private static double fittedBlend(List<JoinedShot> shots, double requested) {
        if (shots.size() < 2 || requested <= 0) {
            return 0;
        }
        double shortest = shots.stream().mapToDouble(JoinedShot::seconds).min().orElse(0);
        // Whole frames: the film is rendered frame-exact (FinishPiece), so this clock must be too.
        double fitted = Math.floor(Math.min(requested, shortest / 3) * FRAME_RATE + 1e-9) / FRAME_RATE;
        return fitted < MIN_BLEND_SECONDS ? 0 : fitted;
    }

    public List<JoinedShot> shots() {
        return shots;
    }

    public double blendSeconds() {
        return blendSeconds;
    }

    public boolean blends() {
        return blendSeconds > 0;
    }

    public double startOf(int index) {
        double start = 0;
        for (int i = 0; i < index; i++) {
            start += shots.get(i).seconds();
        }
        return start - index * blendSeconds;
    }

    /** Where the shot starts in the film, if it is in it. Sound and dialogue are anchored to shots,
     * so they are placed with this -- the same clock the blended picture runs on. */
    public OptionalDouble startOf(UUID shotId) {
        for (int i = 0; i < shots.size(); i++) {
            if (Objects.equals(shots.get(i).shotId(), shotId)) {
                return OptionalDouble.of(startOf(i));
            }
        }
        return OptionalDouble.empty();
    }

    /** Every shot's span on the film's clock, in order. A shot runs into the next one's blend, so
     * consecutive cuts overlap by the blend. */
    public List<FilmCut> cuts() {
        List<FilmCut> cuts = new ArrayList<>(shots.size());
        for (int i = 0; i < shots.size(); i++) {
            double start = round(startOf(i));
            cuts.add(new FilmCut(shots.get(i).shotId(), shots.get(i).shotNumber(), start,
                    round(start + shots.get(i).seconds())));
        }
        return cuts;
    }

    private static double round(double seconds) {
        return Math.round(seconds * 1000) / 1000.0;
    }

    public double totalSeconds() {
        return shots.isEmpty() ? 0 : startOf(shots.size() - 1) + shots.get(shots.size() - 1).seconds();
    }

    /**
     * Each line on the film's clock. A line tied to a shot runs across it, kept clear of the
     * blends at either end so it never sits over two pictures at once; a line given in seconds runs
     * where it says, clipped to the film. Lines placed neither way, or nowhere real, are dropped.
     */
    public List<TimedCaption> place(List<CaptionLine> lines) {
        double total = totalSeconds();
        List<TimedCaption> placed = new ArrayList<>();
        for (CaptionLine line : lines) {
            TimedCaption caption = line.shotNumber() != null ? onShot(line) : inSeconds(line, total);
            if (caption != null && caption.seconds() > 0.2) {
                placed.add(caption);
            }
        }
        placed.sort((a, b) -> Double.compare(a.startSeconds(), b.startSeconds()));
        return placed;
    }

    private TimedCaption onShot(CaptionLine line) {
        for (int i = 0; i < shots.size(); i++) {
            if (Objects.equals(shots.get(i).shotNumber(), line.shotNumber())) {
                double start = startOf(i) + (i > 0 ? blendSeconds : 0);
                double end = startOf(i) + shots.get(i).seconds() - (i < shots.size() - 1 ? blendSeconds : 0);
                return new TimedCaption(line.text().strip(), start, end, line.style(), line.font(), line.position(), line.size(), line.colour());
            }
        }
        return null;
    }

    private static TimedCaption inSeconds(CaptionLine line, double total) {
        if (line.startSeconds() == null || line.endSeconds() == null) {
            return null;
        }
        double start = Math.max(0, line.startSeconds());
        double end = Math.min(total, line.endSeconds());
        return end > start ? new TimedCaption(line.text().strip(), start, end, line.style(), line.font(), line.position(), line.size(), line.colour()) : null;
    }
}
