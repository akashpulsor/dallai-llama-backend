package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.service.clip.finish.JoinedShot;
import com.dalai.llama.postprod.service.clip.finish.ShotTimeline;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FilmFinishCommandTest {

    private final FfmpegClipProcessor ffmpeg = new FfmpegClipProcessor(60, 30);

    @Test
    void blendedJoinsSeekEachShotAndChainPictureAndSoundTogether() {
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(1, 3), new JoinedShot(2, 3), new JoinedShot(3, 4)), 0.4);

        String filter = ffmpeg.blendFilter(timeline, "fade", null);

        assertThat(filter)
                .contains("[v0][v1]xfade=transition=fade:duration=0.400:offset=2.600[x1];")
                .contains("[a0][a1]acrossfade=d=0.400[y1];")
                .contains("[x1][v2]xfade=transition=fade:duration=0.400:offset=5.200[vj];")
                .contains("[y1][a2]acrossfade=d=0.400[a];")
                .endsWith("[vj]null[v]");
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
