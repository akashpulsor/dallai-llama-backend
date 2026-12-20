package com.dalai.llama.postprod.service;

import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatRequest;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatRequest.LlmGatewayMessage;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayClient;
import com.dalai.llama.postprod.service.sound.SpeechDelivery;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Speaks a dialogue line through llm-gateway's ElevenLabs text-to-speech (elevenlabs-tts-v1): the
 * voice id and the emotion's voice settings go as params, the words as the message. The audio
 * comes back as a data: URI, since ElevenLabs answers with the bytes rather than a link. */
@Service
public class LlmGatewayDialogueSpeechService implements DialogueSpeechService {

    private final LlmGatewayClient llmGatewayClient;
    private final String model;

    public LlmGatewayDialogueSpeechService(LlmGatewayClient llmGatewayClient,
                                           @Value("${post-production.llm-gateway.default-tts-model}") String model) {
        this.llmGatewayClient = llmGatewayClient;
        this.model = model;
    }

    @Override
    public AudioGenerationResult speak(UUID tenantId, UUID projectId, String idempotencyKey, String voiceId, String text,
                                       String emotion) {
        return speak(tenantId, projectId, idempotencyKey, voiceId, text, emotion, null);
    }

    @Override
    public AudioGenerationResult speak(UUID tenantId, UUID projectId, String idempotencyKey, String voiceId, String text,
                                       String emotion, String ttsModel) {
        if (voiceId == null || voiceId.isBlank()) {
            throw PostProductionException.badRequest("Choose a voice to speak this line");
        }
        if (text == null || text.isBlank()) {
            throw PostProductionException.badRequest("There are no words to speak");
        }
        Map<String, Object> params = new java.util.HashMap<>(Map.of("voice_id", voiceId, "voice_settings", SpeechDelivery.voiceSettings(emotion)));
        if (ttsModel != null) params.put("tts_model", ttsModel);
        LlmGatewayChatResponse response = llmGatewayClient.chat(tenantId.toString(), idempotencyKey,
                new LlmGatewayChatRequest(model, List.of(new LlmGatewayMessage("user", text)), params, null, null)
                        .withProjectId(projectId));
        if (response == null || response.response() == null || response.response().isBlank()) {
            throw PostProductionException.upstream("llm-gateway returned no speech for this line");
        }
        BigDecimal cost = response.usage() == null ? BigDecimal.ZERO : response.usage().cost();
        return new AudioGenerationResult(response.jobId(), response.response(), cost);
    }
}
