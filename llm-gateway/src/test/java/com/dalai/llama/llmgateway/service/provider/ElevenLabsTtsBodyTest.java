package com.dalai.llama.llmgateway.service.provider;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Which voice model a line is spoken by, and the settings each model accepts. */
class ElevenLabsTtsBodyTest {

    private static final Map<String, Object> SETTINGS = Map.of(
            "stability", new BigDecimal("0.3"), "style", new BigDecimal("0.7"));

    @Test
    void theMultilingualModelStaysTheDefaultAndGetsTheSettingsAsGiven() {
        Map<String, Object> body = ElevenLabsProvider.ttsBody("Namaste", Map.of("voice_settings", SETTINGS));
        assertThat(body).containsEntry("model_id", "eleven_multilingual_v2").containsEntry("voice_settings", SETTINGS);
        assertThat(ElevenLabsProvider.ttsBody("Hi", Map.of("tts_model", "not-a-model"))).containsEntry("model_id", "eleven_multilingual_v2");
    }

    @Test
    void elevenV3GetsOnlyStabilityRoundedToTheValuesItAccepts() {
        Map<String, Object> body = ElevenLabsProvider.ttsBody("আমি খুব খুশি", Map.of("tts_model", "eleven_v3", "voice_settings", SETTINGS));
        assertThat(body).containsEntry("model_id", "eleven_v3").containsEntry("voice_settings", Map.of("stability", 0.0));
        Map<String, Object> calm = ElevenLabsProvider.ttsBody("x", Map.of("tts_model", "eleven_v3",
                "voice_settings", Map.of("stability", new BigDecimal("0.65"))));
        assertThat(calm).containsEntry("voice_settings", Map.of("stability", 0.5));
    }
}
