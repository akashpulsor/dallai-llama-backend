package com.dalai.llama.postprod.service.clip.finish;

import java.util.ArrayList;
import java.util.List;

/**
 * One piece of a blended film, in frames of the joined film.
 *
 * <p>A blended film is rendered piece by piece rather than in one filter graph: a graph that opens
 * every shot at once holds decoded frames for each later shot while the earlier ones play, so its
 * memory grows with the film (a 5-shot 1080x1920 film peaked at 1.7 GB and was OOM-killed; 15 shots
 * did not fit in 3.5 GB). A piece reads at most two short stretches, so memory stays flat whatever
 * the film's length.
 *
 * <p>The pieces, in order: the body of shot 0, the join from shot 0 into shot 1, the body of shot 1,
 * and so on. A join is {@code frames} long and overlaps the last {@code frames} of one shot with the
 * first {@code frames} of the next; a body is what is left of a shot between its joins. Their total
 * is the blended film's length, on the same clock {@link ShotTimeline} places captions and sound on.
 *
 * @param startFrame     a body: its first frame. A join: the first frame of the outgoing shot's tail.
 * @param nextStartFrame a join: the first frame of the incoming shot. A body: -1.
 * @param frames         how many frames the piece lasts.
 */
public record FinishPiece(int startFrame, int nextStartFrame, int frames) {

    public boolean join() {
        return nextStartFrame >= 0;
    }

    public static List<FinishPiece> plan(ShotTimeline timeline, int frameRate) {
        List<JoinedShot> shots = timeline.shots();
        int count = shots.size();
        int blend = timeline.blends() ? Math.max(1, (int) Math.round(timeline.blendSeconds() * frameRate)) : 0;
        // Shot boundaries from the running total, so rounding to frames never accumulates.
        int[] start = new int[count + 1];
        double seconds = 0;
        for (int i = 0; i < count; i++) {
            start[i] = (int) Math.round(seconds * frameRate);
            seconds += shots.get(i).seconds();
        }
        start[count] = (int) Math.round(seconds * frameRate);

        List<FinishPiece> pieces = new ArrayList<>(2 * count);
        for (int i = 0; i < count; i++) {
            int from = start[i] + (i > 0 ? blend : 0);
            int to = start[i + 1] - (i < count - 1 ? blend : 0);
            if (to > from) {
                pieces.add(new FinishPiece(from, -1, to - from));
            }
            if (i < count - 1) {
                pieces.add(new FinishPiece(start[i + 1] - blend, start[i + 1], blend));
            }
        }
        return pieces;
    }
}
