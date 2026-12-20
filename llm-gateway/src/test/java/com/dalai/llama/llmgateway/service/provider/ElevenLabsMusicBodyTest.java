package com.dalai.llama.llmgateway.service.provider;

import com.dalai.llama.llmgateway.dto.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What ElevenLabs is asked to compose: post-production sends the mood as the message and the
 * length in seconds; other callers send params.prompt and music_length_ms. */
class ElevenLabsMusicBodyTest {

    private static CanonicalRequest request(List<ChatMessage> messages, Map<String, Object> params) {
        return new CanonicalRequest("elevenlabs/music-v1", "music", messages, params, 0, null);
    }

    @Test
    void aSoundLayersMoodMessageAndSecondsBecomeThePromptAndLength() {
        Map<String, Object> body = ElevenLabsProvider.musicBody(request(
                List.of(new ChatMessage("user", " Soft santoor, building to a climax ")), Map.of("duration_seconds", 18)));
        assertThat(body).containsEntry("prompt", "Soft santoor, building to a climax").containsEntry("music_length_ms", 18000L);
        assertThat(ElevenLabsProvider.musicBody(request(List.of(new ChatMessage("user", "x")), Map.of("duration_seconds", 1))))
                .containsEntry("music_length_ms", 3000L);
    }

    @Test
    void anExplicitPromptAndLengthWinAndNothingToComposeFromIsRefused() {
        Map<String, Object> body = ElevenLabsProvider.musicBody(request(List.of(new ChatMessage("user", "ignored")),
                Map.of("prompt", "Wedding shehnai", "music_length_ms", 30000, "duration_seconds", 5)));
        assertThat(body).containsEntry("prompt", "Wedding shehnai").containsEntry("music_length_ms", 30000);
        assertThat(ElevenLabsProvider.musicBody(request(List.of(), Map.of()))).isNull();
        assertThat(ElevenLabsProvider.musicBody(request(null, null))).isNull();
    }
}
