package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.service.PostProductionException;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatRequest;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatRequest.LlmGatewayMessage;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kling O3 Pro video-to-video edit on fal.ai, through llm-gateway (which logs each call's cost):
 * one section of video (3-15 s, at least 720x720) and an instruction that calls it @Video1, with up
 * to four reference images it calls @Image1..@Image4. Returns the edited video's URL.
 *
 * <p>Runs for minutes, so it has its own timeout rather than the client's default.
 */
@Component
public class KlingSectionEditor {

    public static final double MIN_SECONDS = 3;
    public static final double MAX_SECONDS = 15;
    public static final int MIN_SIDE = 720;
    public static final int MAX_REFERENCE_IMAGES = 4;

    private final LlmGatewayClient gateway;
    private final String model;
    private final Duration timeout;

    public KlingSectionEditor(LlmGatewayClient gateway,
                              @Value("${post-production.section-edit.model:fal-ai/kling-video/o3/pro/video-to-video/edit}") String model,
                              @Value("${post-production.section-edit.timeout-ms:1300000}") long timeoutMs) {
        this.gateway = gateway;
        this.model = model;
        this.timeout = Duration.ofMillis(timeoutMs);
    }

    public String model() {
        return model;
    }

    public String edit(UUID tenantId, UUID projectId, String sectionUrl, List<String> referenceImageUrls,
                       String prompt, boolean keepAudio, double seconds, String idempotencyKey) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("source_video_url", sectionUrl);
        params.put("keep_audio", keepAudio);
        if (!referenceImageUrls.isEmpty()) params.put("image_urls", referenceImageUrls);
        // Billing only: the gateway prices this model per second of video and strips it before fal.
        params.put("duration_seconds", seconds);
        LlmGatewayChatResponse response = gateway.chat(tenantId.toString(), idempotencyKey,
                new LlmGatewayChatRequest(model, List.of(new LlmGatewayMessage("user", prompt)), params, null, null)
                        .withProjectId(projectId), timeout);
        if (response == null || response.response() == null || response.response().isBlank()) {
            throw PostProductionException.upstream("Kling returned no edited video");
        }
        return response.response();
    }
}
