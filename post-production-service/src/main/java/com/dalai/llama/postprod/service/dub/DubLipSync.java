package com.dalai.llama.postprod.service.dub;

import com.dalai.llama.postprod.domain.LipSyncModel;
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
 * One stretch of film lip-synced to its voice: Sync Lipsync 2 (or 2 Pro) on fal, through
 * llm-gateway, which prices it per second of video and logs the cost against the project. Follows
 * the sound of the voice, so any language works. Minutes per call, so it has its own timeout.
 */
@Component
public class DubLipSync {

    private final LlmGatewayClient gateway;
    private final Duration timeout;

    public DubLipSync(LlmGatewayClient gateway, @Value("${post-production.film-dub.lipsync-timeout-ms:1800000}") long timeoutMs) {
        this.gateway = gateway;
        this.timeout = Duration.ofMillis(timeoutMs);
    }

    /** @return the lip-synced video's URL */
    public String sync(UUID tenantId, UUID projectId, LipSyncModel model, String videoUrl, String audioUrl, double seconds,
                       String idempotencyKey) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("source_video_url", videoUrl);
        params.put("dialogue_audio_url", audioUrl);
        // The picture and the voice are cut to the same length; this keeps the output that length.
        params.put("sync_mode", "cut_off");
        // Billing only: the gateway prices per second and strips it before fal.
        params.put("duration_seconds", seconds);
        LlmGatewayChatResponse response = gateway.chat(tenantId.toString(), idempotencyKey,
                new LlmGatewayChatRequest(model.modelId(), List.of(new LlmGatewayMessage("user", "")), params, null, null)
                        .withProjectId(projectId), timeout);
        if (response == null || response.response() == null || response.response().isBlank()) {
            throw PostProductionException.upstream("Lip-sync returned no video");
        }
        return response.response();
    }
}
