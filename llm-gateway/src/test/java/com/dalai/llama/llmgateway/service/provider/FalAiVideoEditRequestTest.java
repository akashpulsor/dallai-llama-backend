package com.dalai.llama.llmgateway.service.provider;

import com.dalai.llama.llmgateway.dto.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Request mapping for Kling's video-to-video edit (type=video_edit), against fal's published schema
 * for fal-ai/kling-video/o3/pro/video-to-video/edit: {@code prompt}, {@code video_url}, optional
 * {@code image_urls} and {@code keep_audio}. No network: only the body builder is exercised.
 */
class FalAiVideoEditRequestTest {

    private final FalAiProvider provider = new FalAiProvider("http://localhost", "test-key");

    private static CanonicalRequest edit(Map<String, Object> params) {
        return new CanonicalRequest("fal-ai/kling-video/o3/pro/video-to-video/edit", "video_edit",
                List.of(new ChatMessage("user", "Make @Video1 golden hour, outfit as @Image1")), params, 1300000, List.of());
    }

    @Test
    void sendsTheSectionAsVideoUrlAndTheInstructionAsPrompt() {
        Map<String, Object> body = provider.toFalRequestBody(edit(Map.of(
                "source_video_url", "https://minio/section.mp4",
                "image_urls", List.of("https://minio/outfit.png"),
                "keep_audio", true)));

        assertThat(body).containsEntry("video_url", "https://minio/section.mp4");
        assertThat(body).containsEntry("prompt", "Make @Video1 golden hour, outfit as @Image1");
        assertThat(body).containsEntry("image_urls", List.of("https://minio/outfit.png"));
        assertThat(body).containsEntry("keep_audio", true);
    }

    @Test
    void dropsThisCodebasesOwnFieldsThatKlingDoesNotTake() {
        Map<String, Object> body = provider.toFalRequestBody(edit(Map.of(
                "source_video_url", "https://minio/section.mp4",
                "duration_seconds", 5.2,
                "start_seconds", 3,
                "end_seconds", 8)));

        assertThat(body).doesNotContainKeys("source_video_url", "duration_seconds", "start_seconds", "end_seconds");
    }
}
