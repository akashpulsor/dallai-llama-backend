package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ShotTimelineTest {

    private static final List<JoinedShot> FILM = List.of(
            new JoinedShot(1, 3), new JoinedShot(2, 3), new JoinedShot(3, 4), new JoinedShot(4, 4), new JoinedShot(5, 6));

    @Test
    void eachBlendTakesItsSecondsOutOfTheFilm() {
        ShotTimeline timeline = new ShotTimeline(FILM, 0.4);

        assertThat(timeline.blendSeconds()).isEqualTo(0.4);
        assertThat(timeline.startOf(1)).isCloseTo(2.6, within(1e-9));
        assertThat(timeline.startOf(4)).isCloseTo(12.4, within(1e-9));
        assertThat(timeline.totalSeconds()).isCloseTo(18.4, within(1e-9));
    }

    @Test
    void aBlendLongerThanAThirdOfTheShortestShotIsShortened() {
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(1, 1.5), new JoinedShot(2, 5)), 1.2);

        assertThat(timeline.blendSeconds()).isCloseTo(0.5, within(1e-9));
    }

    @Test
    void aBlendTooShortToReadBecomesAStraightCut() {
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(1, 0.3), new JoinedShot(2, 5)), 0.4);

        assertThat(timeline.blends()).isFalse();
        assertThat(timeline.totalSeconds()).isCloseTo(5.3, within(1e-9));
    }

    @Test
    void aShotCaptionStaysClearOfTheBlendsEitherSide() {
        ShotTimeline timeline = new ShotTimeline(FILM, 0.4);

        List<TimedCaption> placed = timeline.place(List.of(new CaptionLine("Maa ki duaayein", 3, null, null)));

        assertThat(placed).singleElement().satisfies(caption -> {
            assertThat(caption.startSeconds()).isCloseTo(5.6, within(1e-9));
            assertThat(caption.endSeconds()).isCloseTo(8.8, within(1e-9));
        });
    }

    @Test
    void secondsCaptionsAreClippedToTheFilmAndUnplaceableOnesDropped() {
        ShotTimeline timeline = new ShotTimeline(FILM, 0);

        List<TimedCaption> placed = timeline.place(List.of(
                new CaptionLine("the end", null, 18.0, 30.0),
                new CaptionLine("nowhere", null, null, null),
                new CaptionLine("no such shot", 9, null, null),
                new CaptionLine("the start", null, 0.0, 2.0)));

        assertThat(placed).extracting(TimedCaption::text).containsExactly("the start", "the end");
        assertThat(placed.get(1).endSeconds()).isEqualTo(20.0);
    }

    @Test
    void cutsAreEachShotsSpanOnTheBlendedClockAndSurviveStorage() {
        java.util.UUID first = java.util.UUID.randomUUID();
        ShotTimeline timeline = new ShotTimeline(List.of(new JoinedShot(first, 1, 3), new JoinedShot(java.util.UUID.randomUUID(), 2, 4)), 0.4);

        List<FilmCut> cuts = timeline.cuts();

        assertThat(cuts).extracting(FilmCut::startSeconds).containsExactly(0.0, 2.6);
        assertThat(cuts).extracting(FilmCut::endSeconds).containsExactly(3.0, 6.6);
        assertThat(cuts.get(0).shotId()).isEqualTo(first);
        assertThat(FilmCut.read(FilmCut.write(cuts))).isEqualTo(cuts);
        assertThat(FilmCut.read("not json")).isEmpty();
        assertThat(FilmCut.write(List.of())).isNull();
    }
}
