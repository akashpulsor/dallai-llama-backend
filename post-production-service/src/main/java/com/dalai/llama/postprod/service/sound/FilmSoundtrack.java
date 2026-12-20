package com.dalai.llama.postprod.service.sound;

import com.dalai.llama.postprod.domain.SoundLayerKind;
import com.dalai.llama.postprod.domain.entity.SoundLayer;
import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;
import com.dalai.llama.postprod.service.clip.finish.ShotTimeline;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Where each sound layer falls in the finished film. A layer is anchored to its shot, so its film
 * time is the shot's start on the film's own clock -- blended joins included, the same
 * {@link ShotTimeline} the picture and captions use -- plus its own offset. Pure.
 */
public final class FilmSoundtrack {

    private FilmSoundtrack() {}

    /** A layer and the moment it starts in the film. */
    public record Placement(SoundLayer layer, long startMs) {}

    /** Every included layer whose shot is in the film and that starts before the film ends, in
     * film order. Layers of shots no longer in the film, or placed past its end, are left out. */
    public static List<Placement> place(ShotTimeline timeline, List<SoundLayer> layers) {
        long filmEndMs = Math.round(timeline.totalSeconds() * 1000);
        List<Placement> placements = new ArrayList<>();
        for (SoundLayer layer : layers) {
            if (!layer.isIncluded()) continue;
            OptionalDouble shotStart = timeline.startOf(layer.getShotId());
            if (shotStart.isEmpty()) continue;
            long start = Math.round(shotStart.getAsDouble() * 1000) + Math.max(0, layer.getOffsetMs());
            if (start >= filmEndMs) continue;
            placements.add(new Placement(layer, start));
        }
        placements.sort(Comparator.comparingLong(Placement::startMs));
        return placements;
    }

    /** A caption for every placed dialogue line that asks for one, running while it is spoken, in
     * the line's own caption look and face (null: the film's) -- its words only, without the
     * [delivery cues] it was acted with. */
    public static List<CaptionLine> dialogueCaptions(List<Placement> placements) {
        List<CaptionLine> lines = new ArrayList<>();
        for (Placement placement : placements) {
            SoundLayer layer = placement.layer();
            String words = SpokenCues.caption(layer.getPrompt());
            if (layer.getKind() != SoundLayerKind.DIALOGUE || !layer.isCaptioned()
                    || words.isBlank() || layer.getDurationSeconds() == null) {
                continue;
            }
            double start = placement.startMs() / 1000.0;
            double end = start + layer.getDurationSeconds().max(BigDecimal.ZERO).doubleValue();
            lines.add(new CaptionLine(words, null, start, end, layer.getCaptionStyle(), layer.getCaptionFont(),
                    layer.getCaptionPosition(), layer.getCaptionSize(), layer.getCaptionColour()));
        }
        return lines;
    }
}
