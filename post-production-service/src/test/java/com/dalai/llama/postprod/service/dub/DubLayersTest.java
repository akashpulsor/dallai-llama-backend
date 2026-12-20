package com.dalai.llama.postprod.service.dub;

import com.dalai.llama.postprod.domain.DubMode;
import com.dalai.llama.postprod.domain.SoundLayerKind;
import com.dalai.llama.postprod.domain.entity.DialogueTranslation;
import com.dalai.llama.postprod.domain.entity.FilmDub;
import com.dalai.llama.postprod.domain.entity.SoundLayer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A dubbed film's sound: dialogue swapped, music and effects kept. */
class DubLayersTest {

    private final UUID shot = UUID.randomUUID();
    private final SoundLayer music = layer(SoundLayerKind.MUSIC, null, "music.mp3", null);
    private final SoundLayer spoken = layer(SoundLayerKind.DIALOGUE, "We are so happy", "line.mp3", "voice-1");
    private final SoundLayer recorded = layer(SoundLayerKind.DIALOGUE, "Thank you all", "mine.m4a", null);

    @Test
    void translatedLinesReplaceTheirOriginalsWithTheirWordsSoundAndLength() {
        FilmDub dub = FilmDub.builder().dubId(UUID.randomUUID()).mode(DubMode.TRANSLATED).language("bn").build();
        DialogueTranslation line = DialogueTranslation.builder().layerId(spoken.getLayerId()).text("আমরা খুব খুশি")
                .bucket("b").objectKey("dubs/lines/x.mp3").durationSeconds(new BigDecimal("1.900")).build();
        List<SoundLayer> layers = DubLayers.swap(dub, List.of(music, spoken, recorded), List.of(line));
        assertThat(layers).hasSize(3);
        assertThat(layers.get(0)).isSameAs(music);
        SoundLayer bengali = layers.get(1);
        assertThat(bengali.getPrompt()).isEqualTo("আমরা খুব খুশি");
        assertThat(bengali.getObjectKey()).isEqualTo("dubs/lines/x.mp3");
        assertThat(bengali.getDurationSeconds()).isEqualByComparingTo("1.9");
        assertThat(bengali.getOffsetMs()).isEqualTo(spoken.getOffsetMs());
        assertThat(spoken.getPrompt()).as("the saved layer is never changed").isEqualTo("We are so happy");
        // An uploaded recording has no voice to re-speak it: it keeps its own sound.
        assertThat(layers.get(2)).isSameAs(recorded);
    }

    @Test
    void anOwnVoiceDubDropsEveryLineAndPlaysTheRecordingFromTheFirstShot() {
        FilmDub dub = FilmDub.builder().dubId(UUID.randomUUID()).mode(DubMode.OWN_VOICE).language("gu")
                .anchorShotId(shot).voiceBucket("b").voiceObjectKey("dubs/1/voice.m4a").voiceSeconds(new BigDecimal("12.5")).build();
        List<SoundLayer> layers = DubLayers.swap(dub, List.of(music, spoken, recorded), List.of());
        assertThat(layers).hasSize(2);
        assertThat(layers.get(0)).isSameAs(music);
        SoundLayer voice = layers.get(1);
        assertThat(voice.getObjectKey()).isEqualTo("dubs/1/voice.m4a");
        assertThat(voice.getShotId()).isEqualTo(shot);
        assertThat(voice.getOffsetMs()).isZero();
        assertThat(voice.isCaptioned()).isFalse();
        assertThat(voice.isIncluded()).isTrue();
    }

    private SoundLayer layer(SoundLayerKind kind, String words, String key, String voiceId) {
        return SoundLayer.builder().layerId(UUID.randomUUID()).shotId(shot).kind(kind).prompt(words).bucket("b")
                .objectKey(key).voiceId(voiceId).offsetMs(500).volumeDb(BigDecimal.ZERO).included(true).captioned(true)
                .durationSeconds(new BigDecimal("2.4")).build();
    }
}
