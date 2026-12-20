package com.dalai.llama.postprod.service.dub;

import com.dalai.llama.postprod.domain.DubLanguage;
import com.dalai.llama.postprod.domain.SoundLayerKind;
import com.dalai.llama.postprod.domain.entity.DialogueTranslation;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.domain.entity.SoundLayer;
import com.dalai.llama.postprod.dto.DubDtos.TranslationLineView;
import com.dalai.llama.postprod.repository.DialogueTranslationRepository;
import com.dalai.llama.postprod.service.PostProductionException;
import com.dalai.llama.postprod.service.clip.FilmAssemblyService;
import com.dalai.llama.postprod.service.clip.finish.FilmCut;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatRequest;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatRequest.LlmGatewayMessage;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.postprod.service.llmgateway.LlmGatewayClient;
import com.dalai.llama.postprod.service.sound.SoundLayerService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A film's dialogue lines in another language: the LLM translates every line at once (so names and
 * tone stay consistent), each kept about as long to say as the original so it still fits its place,
 * and the creator checks and edits them before anything is voiced or lip-synced.
 */
@Service
public class DialogueTranslationService {

    static final String TASK_KEY = "TRANSLATE_DIALOGUE_LINES";

    private final SoundLayerService soundLayers;
    private final DialogueTranslationRepository translations;
    private final FilmAssemblyService films;
    private final LlmGatewayClient gateway;
    private final ObjectMapper objectMapper;
    private final String textModel;

    public DialogueTranslationService(SoundLayerService soundLayers, DialogueTranslationRepository translations,
                                      FilmAssemblyService films, LlmGatewayClient gateway, ObjectMapper objectMapper,
                                      @Value("${post-production.llm-gateway.default-text-model}") String textModel) {
        this.soundLayers = soundLayers;
        this.translations = translations;
        this.films = films;
        this.gateway = gateway;
        this.objectMapper = objectMapper;
        this.textModel = textModel;
    }

    /** The project's spoken lines in film order, each with its translation into {@code language} (if any). */
    @Transactional(readOnly = true)
    public List<TranslationLineView> lines(UUID tenantId, UUID projectId, DubLanguage language) {
        Map<UUID, DialogueTranslation> byLayer = translations.findByProjectIdAndLanguage(projectId, language.code()).stream()
                .filter(t -> tenantId.equals(t.getTenantId()))
                .collect(Collectors.toMap(DialogueTranslation::getLayerId, Function.identity(), (a, b) -> a));
        Map<UUID, Integer> shotNumbers = shotNumbers(projectId);
        return dialogue(tenantId, projectId).stream()
                .map(layer -> view(layer, byLayer.get(layer.getLayerId()), shotNumbers.get(layer.getShotId())))
                .toList();
    }

    /** Translates every line (replacing earlier translations) and returns them for checking. */
    @Transactional
    public List<TranslationLineView> translate(UUID tenantId, UUID projectId, DubLanguage language) {
        if (!language.voiced()) {
            throw PostProductionException.badRequest(language.label() + " is not one our voices speak yet: dub it with your own voice instead");
        }
        List<SoundLayer> lines = dialogue(tenantId, projectId);
        if (lines.isEmpty()) {
            throw PostProductionException.badRequest("This film has no dialogue lines to translate. Add some in Dialogue & sound, or dub with your own voice");
        }
        Map<String, String> translated = parse(ask(tenantId, projectId, language, lines), lines);
        OffsetDateTime now = OffsetDateTime.now();
        for (SoundLayer layer : lines) {
            DialogueTranslation row = translations.findByLayerIdAndLanguage(layer.getLayerId(), language.code())
                    .orElseGet(() -> DialogueTranslation.builder()
                            .translationId(UUID.randomUUID())
                            .tenantId(tenantId)
                            .projectId(projectId)
                            .layerId(layer.getLayerId())
                            .language(language.code())
                            .createdAt(now)
                            .build());
            row.setText(translated.get(layer.getLayerId().toString()));
            row.setSourceText(layer.getPrompt().strip());
            row.setUpdatedAt(now);
            translations.save(row);
        }
        return lines(tenantId, projectId, language);
    }

    /** The creator's own wording for one line. Its old audio no longer matches, so it is voiced again. */
    @Transactional
    public TranslationLineView edit(UUID tenantId, UUID projectId, UUID layerId, DubLanguage language, String text) {
        SoundLayer layer = dialogue(tenantId, projectId).stream()
                .filter(candidate -> candidate.getLayerId().equals(layerId)).findFirst()
                .orElseThrow(() -> PostProductionException.notFound("No such dialogue line in this film"));
        OffsetDateTime now = OffsetDateTime.now();
        DialogueTranslation row = translations.findByLayerIdAndLanguage(layerId, language.code())
                .orElseGet(() -> DialogueTranslation.builder()
                        .translationId(UUID.randomUUID()).tenantId(tenantId).projectId(projectId)
                        .layerId(layerId).language(language.code()).sourceText(layer.getPrompt().strip()).createdAt(now).build());
        row.setText(text.strip());
        row.setUpdatedAt(now);
        translations.save(row);
        return view(layer, row, shotNumbers(projectId).get(layer.getShotId()));
    }

    /** The project's dialogue lines that are in the film and have words, in film order. */
    List<SoundLayer> dialogue(UUID tenantId, UUID projectId) {
        Map<UUID, Integer> order = shotNumbers(projectId);
        return soundLayers.includedForFilm(projectId).stream()
                .filter(layer -> tenantId.equals(layer.getTenantId()))
                .filter(layer -> layer.getKind() == SoundLayerKind.DIALOGUE)
                .filter(layer -> layer.getPrompt() != null && !layer.getPrompt().isBlank())
                .sorted(Comparator.comparing((SoundLayer layer) -> order.getOrDefault(layer.getShotId(), Integer.MAX_VALUE))
                        .thenComparingInt(SoundLayer::getOffsetMs))
                .toList();
    }

    private Map<UUID, Integer> shotNumbers(UUID projectId) {
        Map<UUID, Integer> numbers = new HashMap<>();
        films.latestFinished(projectId).map(FilmRender::getCuts).map(FilmCut::read).orElse(List.of())
                .forEach(cut -> numbers.putIfAbsent(cut.shotId(), cut.shotNumber()));
        return numbers;
    }

    private String ask(UUID tenantId, UUID projectId, DubLanguage language, List<SoundLayer> lines) {
        List<Map<String, Object>> input = new ArrayList<>();
        for (SoundLayer layer : lines) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("id", layer.getLayerId().toString());
            line.put("text", layer.getPrompt().strip());
            line.put("seconds", layer.getDurationSeconds() == null ? null : layer.getDurationSeconds().doubleValue());
            input.add(line);
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(input);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not write the lines to translate", ex);
        }
        LlmGatewayChatResponse response = gateway.chat(tenantId.toString(), "dub-translate-" + projectId + "-" + language.code() + "-" + UUID.randomUUID(),
                new LlmGatewayChatRequest(textModel, List.of(new LlmGatewayMessage("user", json)), null, TASK_KEY,
                        Map.of("targetLanguage", language.label())).withProjectId(projectId));
        if (response == null || response.response() == null || response.response().isBlank()) {
            throw PostProductionException.upstream("The translation came back empty. Try again");
        }
        return response.response();
    }

    /** Pure: the model's JSON answer as layer id -> translated text, requiring every line. Tolerates
     * a ```json fence around it. */
    Map<String, String> parse(String answer, List<SoundLayer> lines) {
        String body = answer.strip();
        int open = body.indexOf('[');
        int close = body.lastIndexOf(']');
        if (open < 0 || close < open) throw PostProductionException.upstream("The translation did not come back as lines. Try again");
        Map<String, String> byId = new HashMap<>();
        try {
            for (JsonNode node : objectMapper.readTree(body.substring(open, close + 1))) {
                String text = node.path("text").asText("").strip();
                if (!text.isEmpty()) byId.put(node.path("id").asText(), text);
            }
        } catch (Exception ex) {
            throw PostProductionException.upstream("The translation did not come back as lines. Try again");
        }
        long missing = lines.stream().filter(layer -> !byId.containsKey(layer.getLayerId().toString())).count();
        if (missing > 0) {
            throw PostProductionException.upstream("The translation missed %d of %d lines. Try again".formatted(missing, lines.size()));
        }
        return byId;
    }

    private static TranslationLineView view(SoundLayer layer, DialogueTranslation row, Integer shotNumber) {
        String original = layer.getPrompt().strip();
        return new TranslationLineView(layer.getLayerId(), shotNumber, original, layer.getDurationSeconds(),
                row == null ? null : row.getText(),
                row == null || !row.voicedAs(layer.getVoiceId()) ? null : row.getDurationSeconds(),
                row != null && !original.equals(row.getSourceText()),
                row != null && row.voicedAs(layer.getVoiceId()),
                layer.getVoiceId() != null && !layer.getVoiceId().isBlank());
    }

}
