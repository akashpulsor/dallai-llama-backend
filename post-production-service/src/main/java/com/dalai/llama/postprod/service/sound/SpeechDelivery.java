package com.dalai.llama.postprod.service.sound;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * How an emotion is carried by ElevenLabs' multilingual voice, whose only lever is two numbers:
 * lower stability and more style read as more energy, the reverse as calmer. Same reading as
 * video-generation-service's NumericVoiceSettingsSceneEnergyStrategy, so a line sounds alike
 * whether it was planned in the screenplay or typed on the timeline.
 */
public final class SpeechDelivery {

    private static final Set<String> HIGH_ENERGY = Set.of(
            "excited", "energetic", "urgent", "panicked", "thrilled", "playful", "joyful", "angry", "intense", "frantic", "happy");
    private static final Set<String> LOW_ENERGY = Set.of(
            "calm", "somber", "sad", "quiet", "serious", "reflective", "melancholic", "gentle", "solemn", "tender", "emotional");

    private SpeechDelivery() {
    }

    /** The {@code voice_settings} for an emotion; a missing or unknown one reads on the expressive
     * side of neutral rather than flat. */
    public static Map<String, BigDecimal> voiceSettings(String emotion) {
        String normalized = emotion == null ? "" : emotion.toLowerCase(Locale.ROOT);
        if (HIGH_ENERGY.stream().anyMatch(normalized::contains)) {
            return settings("0.3", "0.7");
        }
        if (LOW_ENERGY.stream().anyMatch(normalized::contains)) {
            return settings("0.65", "0.25");
        }
        return settings("0.45", "0.45");
    }

    private static Map<String, BigDecimal> settings(String stability, String style) {
        return Map.of("stability", new BigDecimal(stability), "style", new BigDecimal(style));
    }
}
