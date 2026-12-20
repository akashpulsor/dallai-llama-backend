package com.dalai.llama.postprod.service.sound;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.SoundLayerKind;
import com.dalai.llama.postprod.domain.entity.SoundLayer;
import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;
import com.dalai.llama.postprod.service.clip.finish.JoinedShot;
import com.dalai.llama.postprod.service.clip.finish.ShotTimeline;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Where a layer lands in the film: its shot's start on the film's clock plus its offset. */
class FilmSoundtrackTest {

    private final UUID shot1 = UUID.randomUUID(), shot2 = UUID.randomUUID(), shot3 = UUID.randomUUID();

    private ShotTimeline film(double blendSeconds, UUID... order) {
        double[] seconds = {4.0, 6.5, 5.0};
        List<UUID> ids = List.of(shot1, shot2, shot3);
        List<JoinedShot> shots = java.util.Arrays.stream(order)
                .map(id -> new JoinedShot(id, ids.indexOf(id) + 1, seconds[ids.indexOf(id)]))
                .toList();
        return new ShotTimeline(shots, blendSeconds);
    }

    private static SoundLayer layer(UUID shot, int offsetMs, boolean included) {
        return SoundLayer.builder().layerId(UUID.randomUUID()).shotId(shot).kind(SoundLayerKind.SOUND_EFFECT)
                .offsetMs(offsetMs).included(included).build();
    }

    @Test
    void aBellOneAndAHalfSecondsIntoTheThirdShotStartsAfterTheFirstTwoShots() {
        SoundLayer bell = layer(shot3, 1500, true);

        List<FilmSoundtrack.Placement> placed = FilmSoundtrack.place(film(0, shot1, shot2, shot3), List.of(bell));

        assertThat(placed).singleElement().satisfies(p -> {
            assertThat(p.layer()).isSameAs(bell);
            assertThat(p.startMs()).isEqualTo(4000 + 6500 + 1500);
        });
    }

    @Test
    void crossfadesMoveTheSoundWithThePicture() {
        // Two 0.4s blends before shot 3 take 0.8s out of the film; the bell must land 0.8s sooner.
        SoundLayer bell = layer(shot3, 1500, true);

        List<FilmSoundtrack.Placement> placed = FilmSoundtrack.place(film(0.4, shot1, shot2, shot3), List.of(bell));

        assertThat(placed.get(0).startMs()).isEqualTo(4000 + 6500 + 1500 - 800);
    }

    @Test
    void reorderingTheShotsMovesTheLayerWithItsShot() {
        SoundLayer bell = layer(shot3, 0, true);

        List<FilmSoundtrack.Placement> placed = FilmSoundtrack.place(film(0, shot3, shot1, shot2), List.of(bell));

        assertThat(placed.get(0).startMs()).isZero();
    }

    @Test
    void switchedOffLayersAndLayersOfShotsNoLongerInTheFilmAreLeftOut() {
        SoundLayer off = layer(shot1, 0, false);
        SoundLayer orphan = layer(UUID.randomUUID(), 0, true);

        assertThat(FilmSoundtrack.place(film(0, shot1), List.of(off, orphan))).isEmpty();
    }

    @Test
    void aLayerMayRunPastItsShotButNotStartAfterTheFilmEnds() {
        SoundLayer pastShot = layer(shot1, 5000, true);
        SoundLayer pastFilm = layer(shot2, 9000, true);

        List<FilmSoundtrack.Placement> placed = FilmSoundtrack.place(film(0, shot1, shot2), List.of(pastShot, pastFilm));

        assertThat(placed).extracting(FilmSoundtrack.Placement::startMs).containsExactly(5000L);
    }

    @Test
    void layersComeBackInFilmOrder() {
        SoundLayer late = layer(shot2, 1000, true);
        SoundLayer early = layer(shot1, 500, true);

        assertThat(FilmSoundtrack.place(film(0, shot1, shot2), List.of(late, early)))
                .extracting(FilmSoundtrack.Placement::layer).containsExactly(early, late);
    }

    @Test
    void aCaptionedDialogueLineIsCaptionedWhileItIsSpokenInItsOwnLook() {
        SoundLayer line = layer(shot2, 1000, true);
        line.setKind(SoundLayerKind.DIALOGUE);
        line.setPrompt(" Saat janam ka saath ");
        line.setDurationSeconds(new BigDecimal("2.4"));
        line.setCaptioned(true);
        line.setCaptionStyle(CaptionStyle.ELEGANT);
        line.setCaptionFont(CaptionFont.GREAT_VIBES);
        SoundLayer silent = layer(shot1, 0, true);
        silent.setKind(SoundLayerKind.DIALOGUE);
        silent.setPrompt("not captioned");
        silent.setDurationSeconds(BigDecimal.ONE);
        SoundLayer bell = layer(shot1, 0, true);

        List<CaptionLine> captions = FilmSoundtrack.dialogueCaptions(
                FilmSoundtrack.place(film(0, shot1, shot2), List.of(line, silent, bell)));

        assertThat(captions).singleElement().satisfies(caption -> {
            assertThat(caption.text()).isEqualTo("Saat janam ka saath");
            assertThat(caption.startSeconds()).isCloseTo(5.0, within(1e-9));
            assertThat(caption.endSeconds()).isCloseTo(7.4, within(1e-9));
            assertThat(caption.style()).isEqualTo(CaptionStyle.ELEGANT);
            assertThat(caption.font()).isEqualTo(CaptionFont.GREAT_VIBES);
        });
    }

    @Test
    void aDialogueLinesCaptionShowsItsWordsWithoutItsDeliveryCues() {
        SoundLayer line = layer(shot1, 0, true);
        line.setKind(SoundLayerKind.DIALOGUE);
        line.setPrompt("[softly] You are beautiful [short pause] , we make you shine.");
        line.setDurationSeconds(new BigDecimal("3"));
        line.setCaptioned(true);
        SoundLayer onlyCues = layer(shot1, 0, true);
        onlyCues.setKind(SoundLayerKind.DIALOGUE);
        onlyCues.setPrompt("[laughs]");
        onlyCues.setDurationSeconds(BigDecimal.ONE);
        onlyCues.setCaptioned(true);

        List<CaptionLine> captions = FilmSoundtrack.dialogueCaptions(
                FilmSoundtrack.place(film(0, shot1, shot2), List.of(line, onlyCues)));

        assertThat(captions).extracting(CaptionLine::text).containsExactly("You are beautiful, we make you shine.");
    }

    @Test
    void aSpokenCaptionKeepsItsPlaceSizeAndColour() {
        SoundLayer line = layer(shot1, 0, true);
        line.setKind(SoundLayerKind.DIALOGUE);
        line.setPrompt("Haldi... first gold.");
        line.setDurationSeconds(new BigDecimal("2"));
        line.setCaptioned(true);
        line.setCaptionPosition(com.dalai.llama.postprod.domain.CaptionPosition.MIDDLE);
        line.setCaptionSize(com.dalai.llama.postprod.domain.CaptionSize.LARGE);
        line.setCaptionColour("#FFF4D6");

        CaptionLine caption = FilmSoundtrack.dialogueCaptions(FilmSoundtrack.place(film(0, shot1, shot2), List.of(line))).get(0);

        assertThat(caption.position()).isEqualTo(com.dalai.llama.postprod.domain.CaptionPosition.MIDDLE);
        assertThat(caption.size()).isEqualTo(com.dalai.llama.postprod.domain.CaptionSize.LARGE);
        assertThat(caption.colour()).isEqualTo("#FFF4D6");
    }
}
