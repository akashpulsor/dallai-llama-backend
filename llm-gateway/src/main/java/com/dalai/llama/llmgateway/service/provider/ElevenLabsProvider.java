package com.dalai.llama.llmgateway.service.provider;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * ElevenLabs -- a real, direct provider (not behind the fal.ai meta-provider), same principle as
 * GoogleGeminiProvider: one adapter, one credential set, calling ElevenLabs' actual documented
 * REST API rather than best-effort field-name guesses (unlike the fal.ai voice/lip-sync models,
 * ElevenLabs' contract is stable and well-known).
 *
 * <p>Two operations: TTS ({@code POST /v1/text-to-speech/{voice_id}}, an already-registered
 * voice speaking new text) and voice cloning ({@code POST /v1/voices/add}, {@code type=
 * "voice_clone"} -- a real, separate multipart-upload contract: ElevenLabs wants an audio file,
 * not a URL, so {@code params.reference_audio_url} is downloaded here and re-uploaded as
 * multipart). Cloning returns a {@code voice_id} (no {@code text} param, mirroring
 * {@code FalAiProvider}'s voice_clone convention) which the caller then feeds straight into a
 * {@code type="tts"} call on this same provider to actually synthesize speech in that voice --
 * cloning alone never produces audio, ElevenLabs has no clone+synthesize fused endpoint the way
 * fal.ai's MiniMax model does.
 *
 * <p><b>Content shape is different from every other provider here on purpose:</b> ElevenLabs'
 * TTS call returns raw audio bytes synchronously (audio/mpeg), not a hosted URL to poll/fetch --
 * there's no intermediate provider-hosted URL the way fal.ai's queue API or Seedance's output
 * has. Rather than give llm-gateway its own MinIO write path (a real boundary it has deliberately
 * not crossed so far -- see doc's "v1 does not persist response content" note), the bytes are
 * returned as a {@code data:audio/mpeg;base64,...} URI in {@link LlmResponse#content()}. The
 * calling service's own asset-persistence step (already built for both video-generation-service
 * and post-production-service) decodes and stores it exactly like any other result.
 */
@Slf4j
@Component
public class ElevenLabsProvider implements LlmProvider {

    /** Business-decided revenue line, not a discovered ElevenLabs cost -- see cloneVoice's own
     * comment. Priced at the same real per-character rate elevenlabs-tts-v1's rate_card row uses. */
    private static final int FLAT_CLONE_CHARGE_CHAR_EQUIVALENT = 1000;

    private final WebClient webClient;
    private final PreProductionVoiceReferenceClient preProductionVoiceReferenceClient;
    private final String apiKey;

    public ElevenLabsProvider(
            @Value("${llm-gateway.elevenlabs.base-url}") String baseUrl,
            @Value("${llm-gateway.elevenlabs.api-key}") String apiKey,
            PreProductionVoiceReferenceClient preProductionVoiceReferenceClient
    ) {
        this.apiKey = apiKey;
        this.preProductionVoiceReferenceClient = preProductionVoiceReferenceClient;
        // Same 256KB-default-buffer problem as GoogleGeminiProvider -- raw audio/mpeg bytes,
        // base64-inlined into LlmResponse.content, routinely exceed that for anything beyond a
        // couple seconds of speech. 16MB matches creator-service's proven GoogleGenAiClientFactory
        // value.
        this.webClient = WebClient.builder()
                .baseUrl(baseUrl)
                .exchangeStrategies(ExchangeStrategies.builder()
                        .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                        .build())
                .build();
    }

    @Override
    public String providerId() {
        return "elevenlabs";
    }

    @Override
    public Mono<LlmResponse> generate(CanonicalRequest request) {
        if (apiKey == null || apiKey.isBlank()) {
            return Mono.error(new LlmProviderException("ELEVENLABS_API_KEY is not configured", false));
        }
        if ("voice_clone".equals(request.modelType())) {
            return cloneVoice(request);
        }
        if ("music".equals(request.modelType())) {
            return composeMusic(request);
        }
        if (!"tts".equals(request.modelType())) {
            return Mono.error(new LlmProviderException(
                    "ElevenLabsProvider only supports type=tts, type=voice_clone, or type=music, got " + request.modelType(), false));
        }
        Map<String, Object> params = request.params() == null ? Map.of() : request.params();
        String voiceId = String.valueOf(params.getOrDefault("voice_id", ""));
        if (voiceId.isBlank()) {
            return Mono.error(new LlmProviderException("params.voice_id is required for ElevenLabs TTS", false));
        }
        String text = request.messages() == null ? "" : request.messages().stream()
                .filter(m -> "user".equalsIgnoreCase(m.role()))
                .map(m -> m.content() == null ? "" : m.content())
                .reduce((a, b) -> a + "\n" + b)
                .orElse("");

        Map<String, Object> body = ttsBody(text, params);
        // Only the resolver's typed directive may add a provider language parameter. The
        // eleven_multilingual_v2 mapping is OMIT, because ElevenLabs rejects language_code.
        ProviderLanguageDirective languageDirective = request.languageDirective();
        if (languageDirective != null && languageDirective.shouldSendToProvider()) {
            body.put(languageDirective.providerParameterName(), languageDirective.providerLanguageCode());
        }

        int timeoutMs = request.timeoutMs() > 0 ? request.timeoutMs() : 30000;
        return webClient.post()
                .uri("/v1/text-to-speech/{voiceId}", voiceId)
                .header("xi-api-key", apiKey)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(byte[].class)
                .timeout(Duration.ofMillis(timeoutMs))
                .map(audioBytes -> {
                    if (audioBytes == null || audioBytes.length == 0) {
                        throw new LlmProviderException("ElevenLabs returned no audio", false);
                    }
                    String dataUri = "data:audio/mpeg;base64," + Base64.getEncoder().encodeToString(audioBytes);
                    // Character count as "input tokens" so LlmGatewayService.computeCost's existing
                    // generic input-token-cost path bills this correctly with zero new billing logic
                    // -- ElevenLabs' own real rate is $/1000 characters (eleven_multilingual_v2 =
                    // $0.10/1000 chars under their May-2026 pay-as-you-go pricing, 1 char = 1 credit),
                    // which is exactly what a per-input-token rate_card row already expresses.
                    return new LlmResponse(dataUri, text.length(), 0, "COMPLETED", java.util.List.of());
                })
                .onErrorMap(WebClientResponseException.class, ex -> new LlmProviderException(
                        "ElevenLabs call failed status=%s body=%s".formatted(ex.getStatusCode(), ex.getResponseBodyAsString()),
                        ex.getStatusCode().is5xxServerError(), ex))
                .onErrorMap(ex -> !(ex instanceof LlmProviderException), ex ->
                        new LlmProviderException("ElevenLabs call failed: " + ex.getMessage(), true, ex));
    }

    /** {@code params.cast_profile_id} is resolved through pre-production-service using trusted
     * request context, then re-uploaded as multipart to {@code POST /v1/voices/add} -- ElevenLabs'
     * actual documented contract takes a file, not a URL. {@code params.name} is optional; without
     * it every clone would collide on ElevenLabs' own default name, so a unique fallback is
     * generated. Result content is the bare {@code voice_id} string, same shape a caller gets back
     * from fal.ai's voice_clone (no synthesized audio -- see class javadoc). */
    private Mono<LlmResponse> cloneVoice(CanonicalRequest request) {
        Map<String, Object> params = request.params() == null ? Map.of() : request.params();
        UUID castProfileId = castProfileId(params);
        String name = String.valueOf(params.getOrDefault("name", "")).isBlank()
                ? "clone-" + UUID.randomUUID()
                : String.valueOf(params.get("name"));
        int timeoutMs = request.timeoutMs() > 0 ? request.timeoutMs() : 60000;

        return preProductionVoiceReferenceClient.fetch(request.requestContext(), castProfileId)
                .flatMap(reference -> {
                    if (reference.bytes() == null || reference.bytes().length == 0) {
                        return Mono.error(new LlmProviderException("Cast profile returned no audio to clone from", false));
                    }
                    MultipartBodyBuilder multipart = new MultipartBodyBuilder();
                    multipart.part("name", name);
                    // The field is "files" (repeatable), not "files[]": ElevenLabs answers 422
                    // "body.files: Field required" to the bracketed name and no voice is cloned.
                    multipart.part("files", new ByteArrayResource(reference.bytes()) {
                        @Override
                        public String getFilename() {
                            return reference.filename();
                        }
                    }).contentType(reference.contentType());
                    return webClient.post()
                            .uri("/v1/voices/add")
                            .header("xi-api-key", apiKey)
                            .body(BodyInserters.fromMultipartData(multipart.build()))
                            .retrieve()
                            .bodyToMono(Map.class)
                            .timeout(Duration.ofMillis(timeoutMs));
                })
                .timeout(Duration.ofMillis(timeoutMs))
                .map(response -> {
                    Object voiceId = response == null ? null : response.get("voice_id");
                    if (voiceId == null || String.valueOf(voiceId).isBlank()) {
                        throw new LlmProviderException("ElevenLabs voice clone response had no voice_id: " + response, false);
                    }
                    // Cloning itself carries no ElevenLabs credit cost (not draw from the character
                    // pool the way TTS/music are) -- deliberately charged anyway as a flat,
                    // business-decided revenue line rather than passed through at raw cost: billed
                    // as a fixed 1000-character-equivalent at TTS's own real per-character rate
                    // (rate_card.input_token_cost, same row shape as elevenlabs-tts-v1), so the
                    // number stays tied to a real published rate rather than an invented one.
                    return new LlmResponse(String.valueOf(voiceId), FLAT_CLONE_CHARGE_CHAR_EQUIVALENT, 0, "COMPLETED", java.util.List.of());
                })
                .onErrorMap(WebClientResponseException.class, ex -> new LlmProviderException(
                        "ElevenLabs voice clone call failed status=%s body=%s".formatted(ex.getStatusCode(), ex.getResponseBodyAsString()),
                        ex.getStatusCode().is5xxServerError(), ex))
                .onErrorMap(ex -> !(ex instanceof LlmProviderException), ex ->
                        new LlmProviderException("ElevenLabs voice clone call failed: " + ex.getMessage(), true, ex));
    }

    private UUID castProfileId(Map<String, Object> params) {
        String value = String.valueOf(params.getOrDefault("cast_profile_id", ""));
        if (value.isBlank() || "null".equals(value)) {
            throw new LlmProviderException("params.cast_profile_id is required for ElevenLabs voice cloning", false);
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new LlmProviderException("params.cast_profile_id must be a UUID", false, ex);
        }
    }

    /** Verified against ElevenLabs' real, documented {@code POST /v1/music} -- {@code prompt}
     * (the only field this codebase's callers ever set; {@code composition_plan} is a separate,
     * mutually-exclusive way to shape the request this pass doesn't build) and
     * {@code music_length_ms} (3000-600000, only valid alongside {@code prompt}) in; raw audio
     * bytes out, synchronously -- same non-hosted-URL shape as TTS, so it's wrapped in the same
     * {@code data:audio/mpeg;base64,...} convention. */
    private Mono<LlmResponse> composeMusic(CanonicalRequest request) {
        Map<String, Object> body = musicBody(request);
        if (body == null) {
            return Mono.error(new LlmProviderException("params.prompt is required for ElevenLabs music generation", false));
        }

        int timeoutMs = request.timeoutMs() > 0 ? request.timeoutMs() : 60000;
        return webClient.post()
                .uri("/v1/music")
                .header("xi-api-key", apiKey)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(byte[].class)
                .timeout(Duration.ofMillis(timeoutMs))
                .map(audioBytes -> {
                    if (audioBytes == null || audioBytes.length == 0) {
                        throw new LlmProviderException("ElevenLabs returned no music audio", false);
                    }
                    String dataUri = "data:audio/mpeg;base64," + Base64.getEncoder().encodeToString(audioBytes);
                    return new LlmResponse(dataUri, 0, 0, "COMPLETED", java.util.List.of());
                })
                .onErrorMap(WebClientResponseException.class, ex -> new LlmProviderException(
                        "ElevenLabs music call failed status=%s body=%s".formatted(ex.getStatusCode(), ex.getResponseBodyAsString()),
                        ex.getStatusCode().is5xxServerError(), ex))
                .onErrorMap(ex -> !(ex instanceof LlmProviderException), ex ->
                        new LlmProviderException("ElevenLabs music call failed: " + ex.getMessage(), true, ex));
    }

    /**
     * The /v1/music body, or null when there is nothing to compose from. The prompt is
     * {@code params.prompt}, else the user message -- post-production's sound layers send the mood
     * as the message, the way every other model is asked. The length is {@code music_length_ms},
     * else {@code duration_seconds}, kept inside the 3-600 s ElevenLabs accepts.
     */
    static Map<String, Object> musicBody(CanonicalRequest request) {
        Map<String, Object> params = request.params() == null ? Map.of() : request.params();
        Object given = params.get("prompt");
        String prompt = given == null ? "" : String.valueOf(given).trim();
        if (prompt.isEmpty() && request.messages() != null) {
            prompt = request.messages().stream()
                    .filter(m -> "user".equalsIgnoreCase(m.role()) && m.content() != null)
                    .map(m -> m.content().trim())
                    .reduce((a, b) -> a + "\n" + b)
                    .orElse("");
        }
        if (prompt.isEmpty()) return null;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("prompt", prompt);
        Object lengthMs = params.get("music_length_ms");
        if (lengthMs == null && params.get("duration_seconds") instanceof Number seconds) {
            lengthMs = Math.max(3000L, Math.min(600000L, Math.round(seconds.doubleValue() * 1000)));
        }
        if (lengthMs != null) body.put("music_length_ms", lengthMs);
        Object forceInstrumental = params.get("force_instrumental");
        if (forceInstrumental != null) body.put("force_instrumental", forceInstrumental);
        return body;
    }

    /** The voice models a caller may ask for with params.tts_model. eleven_v3 speaks Bengali, Telugu,
     * Marathi, Punjabi and the other Indian languages eleven_multilingual_v2 (Hindi and Tamil only)
     * does not; the language is carried by the words themselves, in their own script. */
    static final java.util.Set<String> TTS_MODELS = java.util.Set.of("eleven_multilingual_v2", "eleven_v3");
    static final String DEFAULT_TTS_MODEL = "eleven_multilingual_v2";

    /** The text-to-speech body: the words, the model, and the caller's voice settings. Settings are a
     * pure passthrough for the multilingual model; eleven_v3 takes only stability, and only 0.0
     * (creative), 0.5 (natural) or 1.0 (robust), so the requested stability goes to the nearest. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> ttsBody(String text, Map<String, Object> params) {
        Object requested = params.get("tts_model");
        String model = requested != null && TTS_MODELS.contains(requested.toString()) ? requested.toString() : DEFAULT_TTS_MODEL;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        body.put("model_id", model);
        Object settings = params.get("voice_settings");
        if (settings instanceof Map<?, ?> map && "eleven_v3".equals(model)) {
            Object stability = ((Map<String, Object>) map).get("stability");
            double value = stability == null ? 0.5 : Double.parseDouble(stability.toString());
            body.put("voice_settings", Map.of("stability", value < 0.4 ? 0.0 : value < 0.8 ? 0.5 : 1.0));
        } else if (settings != null) {
            body.put("voice_settings", settings);
        }
        return body;
    }
}
