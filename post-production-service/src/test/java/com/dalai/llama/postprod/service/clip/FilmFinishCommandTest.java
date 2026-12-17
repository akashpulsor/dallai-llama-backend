package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.service.clip.finish.FinishPiece;
import com.dalai.llama.postprod.service.clip.finish.JoinedShot;
import com.dalai.llama.postprod.service.clip.finish.ShotTimeline;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FilmFinishCommandTest {

    private final FfmpegClipProcessor ffmpeg = new FfmpegClipProcessor(60, 30);

    @Test
    void aBlendedFilmIsCutIntoBodiesAndJoinsThatAddUpToTheTimeline() {
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(1, 3), new JoinedShot(2, 3), new JoinedShot(3, 4)), 0.4);

        List<FinishPiece> pieces = FinishPiece.plan(timeline, 30);

        assertThat(pieces).containsExactly(
                new FinishPiece(0, -1, 78),      // shot 1 up to its tail
                new FinishPiece(78, 90, 12),     // shot 1's tail blended into shot 2's head
                new FinishPiece(102, -1, 66),
                new FinishPiece(168, 180, 12),
                new FinishPiece(192, -1, 108));
        assertThat(pieces.stream().mapToInt(FinishPiece::frames).sum() / 30.0).isEqualTo(timeline.totalSeconds());
    }

    @Test
    void aPieceReadsOnlyTheStretchesItNeedsWithCappedThreads() {
        List<String> join = ffmpeg.buildPieceCommand(Path.of("film.mp4"), new FinishPiece(168, 180, 12), "circleopen",
                Path.of("piece.mov"));

        assertThat(join.stream().filter("-i"::equals)).hasSize(2);
        assertThat(join).containsSequence("-threads", "2", "-ss", "4.600", "-t", "2.400", "-i", "film.mp4");
        assertThat(String.join(" ", join)).contains("xfade=transition=circleopen:duration=0.400:offset=0[pv]")
                .contains("acrossfade=d=0.400[pa]").contains("trim=end_frame=12,");
    }

    @Test
    void aJoinWithoutAnEffectCutsHalfwaySoItKeepsItsLength() {
        String cut = String.join(" ", ffmpeg.buildPieceCommand(Path.of("film.mp4"), new FinishPiece(78, 90, 12), null,
                Path.of("piece.mov")));

        assertThat(cut).doesNotContain("xfade").contains("trim=end_frame=6[cv0]").contains("concat=n=2:v=1:a=1")
                .contains("atrim=end=0.400");
    }

    @Test
    void thePiecesAreJoinedByOneDecoderWithTheCaptionsBurnedIn() {
        List<String> command = ffmpeg.buildJoinPiecesCommand(Path.of("pieces.txt"), Path.of("captions.ass"), Path.of("out.mp4"));

        assertThat(command).containsSequence("-f", "concat", "-safe", "0", "-i", "pieces.txt",
                "-vf", "subtitles=filename='captions.ass'");
        assertThat(command.stream().filter("-i"::equals)).hasSize(1);
    }

    @Test
    void captionsAloneAreOneInputWithTheSoundCopied() {
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(1, 3)), 0);

        List<String> command = ffmpeg.buildFinishCommand(Path.of("film.mp4"), timeline,
                FilmTransition.CUT, Path.of("captions.ass"), Path.of("out.mp4"));

        assertThat(command).containsSequence("-i", "film.mp4", "-vf", "subtitles=filename='captions.ass'");
        assertThat(command).containsSequence("-c:a", "copy");
        assertThat(command.stream().filter("-i"::equals)).hasSize(1);
    }
}
