package com.dalai.llama.preprod.service;

import com.dalai.llama.preprod.domain.CharacterType;
import com.dalai.llama.preprod.domain.entity.SceneLook;
import com.dalai.llama.preprod.domain.entity.SceneLook.Source;
import com.dalai.llama.preprod.domain.entity.ScreenplayScene;
import com.dalai.llama.preprod.domain.entity.Script;
import com.dalai.llama.preprod.domain.entity.ScriptCharacter;
import com.dalai.llama.preprod.domain.entity.Shot;
import com.dalai.llama.preprod.repository.ProjectRepository;
import com.dalai.llama.preprod.repository.SceneLookRepository;
import com.dalai.llama.preprod.repository.ScreenplaySceneCharacterRepository;
import com.dalai.llama.preprod.repository.ScreenplaySceneRepository;
import com.dalai.llama.preprod.repository.ScriptCharacterRepository;
import com.dalai.llama.preprod.repository.ScriptRepository;
import com.dalai.llama.preprod.repository.ShotRepository;
import com.dalai.llama.preprod.service.generation.IdentityText;
import com.dalai.llama.preprod.service.generation.JsonExtraction;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatRequest;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatRequest.LlmGatewayMessage;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayClient;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Plans how every scene of a film must look before any still is drawn: what each person wears in it
 * and the small real-world details the moment needs. One text call per film -- all scenes together,
 * so a bride keeps one outfit through one ceremony and changes for the next -- stored in
 * {@code scene_look} and planned again only when the story, people or scenes change.
 *
 * <p>A creator's own entry (source CREATOR) sits beside the plan and always wins over it.
 */
@Slf4j
@Service
public class SceneLookService {

    static final String TASK_KEY = "PRE_PROD_SCENE_LOOK";

    private final ProjectRepository projectRepository;
    private final ShotRepository shotRepository;
    private final ScreenplaySceneRepository sceneRepository;
    private final ScreenplaySceneCharacterRepository sceneCharacterRepository;
    private final ScriptRepository scriptRepository;
    private final ScriptCharacterRepository characterRepository;
    private final SceneLookRepository sceneLookRepository;
    private final LlmGatewayClient llmGatewayClient;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate ownTransaction;
    private final String model;

    public SceneLookService(ProjectRepository projectRepository, ShotRepository shotRepository, ScreenplaySceneRepository sceneRepository,
                            ScreenplaySceneCharacterRepository sceneCharacterRepository, ScriptRepository scriptRepository,
                            ScriptCharacterRepository characterRepository, SceneLookRepository sceneLookRepository,
                            LlmGatewayClient llmGatewayClient, ObjectMapper objectMapper,
                            PlatformTransactionManager transactionManager,
                            @Value("${pre-production.llm-gateway.default-text-model}") String model) {
        this.projectRepository = projectRepository;
        this.shotRepository = shotRepository;
        this.sceneRepository = sceneRepository;
        this.sceneCharacterRepository = sceneCharacterRepository;
        this.scriptRepository = scriptRepository;
        this.characterRepository = characterRepository;
        this.sceneLookRepository = sceneLookRepository;
        this.llmGatewayClient = llmGatewayClient;
        this.objectMapper = objectMapper.copy().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        // A re-plan replaces the film's PLANNED rows on its own; two stills planning at once must not
        // roll back the image generation they were called from.
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.model = model;
    }

    /** One scene's look: each person's outfit by script character id, and the moment's details. */
    public record ScenePlan(String moment, Map<UUID, Entry> wardrobe, Entry details) {
        static final ScenePlan EMPTY = new ScenePlan(null, Map.of(), null);
    }

    public record Entry(String value, Source source) {
    }

    /** One row of the film's look as a creator sees it: {@code characterId} null is the details row. */
    public record SceneLookView(UUID sceneId, Integer sceneNumber, String sceneSlug, UUID characterId,
                                String characterName, String value, Source source) {
    }

    /** What one person wears in a scene: the creator's entry for that scene, else the creator's
     * wardrobe note for the whole film (supervised), else the plan, else the script's description. */
    public static String outfitFor(ScenePlan plan, UUID characterId, String castWardrobeNote, String scriptLook) {
        Entry scene = plan == null || characterId == null ? null : plan.wardrobe().get(characterId);
        if (scene != null && scene.source() == Source.CREATOR) return scene.value();
        if (!isBlank(castWardrobeNote)) return castWardrobeNote;
        if (scene != null) return scene.value();
        return isBlank(scriptLook) ? null : scriptLook;
    }

    /** The look of the scene {@code shot} belongs to, planning the film first when its inputs changed.
     * A failed plan keeps whatever was stored: a still is never blocked on it. */
    public ScenePlan forShot(UUID tenantId, Shot shot) {
        if (shot.getScreenplaySceneId() == null) return ScenePlan.EMPTY;
        return plans(tenantId, shot.getProjectId()).getOrDefault(shot.getScreenplaySceneId(), ScenePlan.EMPTY);
    }

    public List<SceneLookView> view(UUID tenantId, UUID projectId) {
        requireProject(tenantId, projectId);
        Film film = film(projectId);
        Map<UUID, ScenePlan> plans = plans(tenantId, projectId);
        Map<UUID, ScriptCharacter> people = film.people().stream().collect(Collectors.toMap(ScriptCharacter::getId, c -> c));
        List<SceneLookView> rows = new ArrayList<>();
        for (ScreenplayScene scene : film.scenes()) {
            ScenePlan plan = plans.getOrDefault(scene.getId(), ScenePlan.EMPTY);
            Entry details = plan.details();
            rows.add(new SceneLookView(scene.getId(), scene.getSceneNumber(), scene.getSlug(), null, null,
                    details == null ? null : details.value(), details == null ? null : details.source()));
            for (UUID personId : film.peopleByScene().getOrDefault(scene.getId(), Set.of())) {
                Entry outfit = plan.wardrobe().get(personId);
                rows.add(new SceneLookView(scene.getId(), scene.getSceneNumber(), scene.getSlug(), personId,
                        people.get(personId).getCharacterName(),
                        outfit == null ? null : outfit.value(), outfit == null ? null : outfit.source()));
            }
        }
        return rows;
    }

    /** A creator's own outfit ({@code characterId} set) or details for a scene; blank hands it back to the plan. */
    public void set(UUID tenantId, UUID projectId, UUID sceneId, UUID characterId, String value) {
        requireProject(tenantId, projectId);
        Film film = film(projectId);
        if (film.scenes().stream().noneMatch(s -> s.getId().equals(sceneId))) {
            throw PreProductionException.notFound("No scene " + sceneId + " in project " + projectId);
        }
        if (characterId != null && !film.peopleByScene().getOrDefault(sceneId, Set.of()).contains(characterId)) {
            throw PreProductionException.badRequest("That person is not in scene " + sceneId);
        }
        ownTransaction.executeWithoutResult(status -> {
            SceneLook mine = sceneLookRepository.findByProjectId(projectId).stream()
                    .filter(row -> row.getSource() == Source.CREATOR && row.getScreenplaySceneId().equals(sceneId)
                            && Objects.equals(row.getScriptCharacterId(), characterId))
                    .findFirst().orElse(null);
            if (value == null || value.isBlank()) {
                if (mine != null) sceneLookRepository.delete(mine);
                return;
            }
            OffsetDateTime now = OffsetDateTime.now();
            if (mine == null) {
                mine = SceneLook.builder().tenantId(tenantId).projectId(projectId).screenplaySceneId(sceneId)
                        .scriptCharacterId(characterId).source(Source.CREATOR).createdAt(now).build();
            }
            mine.setValue(value.trim());
            mine.setUpdatedAt(now);
            sceneLookRepository.save(mine);
        });
    }

    private void requireProject(UUID tenantId, UUID projectId) {
        projectRepository.findByIdAndTenantId(projectId, tenantId)
                .orElseThrow(() -> PreProductionException.notFound("No project " + projectId));
    }

    private Map<UUID, ScenePlan> plans(UUID tenantId, UUID projectId) {
        Film film = film(projectId);
        if (film.scenes().isEmpty()) return Map.of();
        List<SceneLook> stored = sceneLookRepository.findByProjectId(projectId);
        Map<String, String> variables = variables(film);
        String hash = sha256(variables.toString());
        boolean planned = stored.stream().anyMatch(row -> row.getSource() == Source.PLANNED && hash.equals(row.getInputHash()));
        if (!planned) {
            try {
                stored = replan(tenantId, projectId, film, variables, hash, stored);
            } catch (RuntimeException e) {
                log.warn("scene-look plan failed, using what is stored projectId={} error={}", projectId, e.getMessage());
            }
        }
        return assemble(film, stored);
    }

    private List<SceneLook> replan(UUID tenantId, UUID projectId, Film film, Map<String, String> variables,
                                   String hash, List<SceneLook> stored) {
        LlmGatewayChatResponse response = llmGatewayClient.chat(tenantId.toString(),
                "scene-look-" + projectId + "-" + hash.substring(0, 16),
                new LlmGatewayChatRequest(model, List.of(new LlmGatewayMessage("user", "")),
                        JsonExtraction.JSON_MODE_PARAMS, TASK_KEY, variables).withProjectId(projectId));
        if (response == null || response.response() == null || response.response().isBlank()) {
            throw PreProductionException.upstream("the scene-look plan returned nothing");
        }
        List<SceneLook> planned = parse(JsonExtraction.stripCodeFence(response.response()), tenantId, projectId, film, hash);
        List<SceneLook> creator = stored.stream().filter(row -> row.getSource() == Source.CREATOR).toList();
        ownTransaction.executeWithoutResult(status -> {
            sceneLookRepository.deleteAll(sceneLookRepository.findByProjectId(projectId).stream()
                    .filter(row -> row.getSource() == Source.PLANNED).toList());
            sceneLookRepository.flush();
            sceneLookRepository.saveAll(planned);
        });
        List<SceneLook> all = new ArrayList<>(creator);
        all.addAll(planned);
        return all;
    }

    List<SceneLook> parse(String json, UUID tenantId, UUID projectId, Film film, String hash) {
        PlanJson plan;
        try {
            plan = objectMapper.readValue(json, PlanJson.class);
        } catch (Exception e) {
            throw PreProductionException.upstream("the scene-look plan was not valid JSON", e);
        }
        Map<Integer, ScreenplayScene> sceneByNumber = film.scenes().stream()
                .collect(Collectors.toMap(ScreenplayScene::getSceneNumber, s -> s, (a, b) -> a));
        Map<String, ScriptCharacter> personByKey = film.people().stream()
                .collect(Collectors.toMap(ScriptCharacter::getCharacterKey, c -> c, (a, b) -> a));
        OffsetDateTime now = OffsetDateTime.now();
        Function<String, SceneLook.SceneLookBuilder> row = value -> SceneLook.builder().tenantId(tenantId)
                .projectId(projectId).value(value.trim()).source(Source.PLANNED).inputHash(hash).createdAt(now).updatedAt(now);
        List<SceneLook> rows = new ArrayList<>();
        for (SceneJson scene : plan.scenes() == null ? List.<SceneJson>of() : plan.scenes()) {
            ScreenplayScene target = scene.scene() == null ? null : sceneByNumber.get(scene.scene());
            if (target == null) continue;
            Set<UUID> inScene = film.peopleByScene().getOrDefault(target.getId(), Set.of());
            Set<UUID> dressed = new LinkedHashSet<>();
            for (OutfitJson outfit : scene.wardrobe() == null ? List.<OutfitJson>of() : scene.wardrobe()) {
                ScriptCharacter person = outfit.person() == null ? null : personByKey.get(outfit.person().trim());
                if (person == null || !inScene.contains(person.getId()) || isBlank(outfit.outfit())
                        || !dressed.add(person.getId())) continue;
                rows.add(row.apply(outfit.outfit()).screenplaySceneId(target.getId()).scriptCharacterId(person.getId()).build());
            }
            List<String> details = scene.details() == null ? List.of()
                    : scene.details().stream().filter(d -> !isBlank(d)).map(String::trim).toList();
            if (!details.isEmpty()) {
                rows.add(row.apply(String.join("; ", details)).screenplaySceneId(target.getId()).build());
            }
        }
        if (rows.isEmpty()) throw PreProductionException.upstream("the scene-look plan named no known scene or person");
        return rows;
    }

    private Map<UUID, ScenePlan> assemble(Film film, List<SceneLook> stored) {
        Map<UUID, ScenePlan> plans = new LinkedHashMap<>();
        for (ScreenplayScene scene : film.scenes()) {
            Map<UUID, Entry> wardrobe = new LinkedHashMap<>();
            Entry details = null;
            for (SceneLook row : stored) {
                if (!scene.getId().equals(row.getScreenplaySceneId())) continue;
                Entry entry = new Entry(row.getValue(), row.getSource());
                if (row.getScriptCharacterId() == null) {
                    details = preferCreator(details, entry);
                } else {
                    wardrobe.merge(row.getScriptCharacterId(), entry, SceneLookService::preferCreator);
                }
            }
            plans.put(scene.getId(), new ScenePlan(scene.getSummary(), wardrobe, details));
        }
        return plans;
    }

    private static Entry preferCreator(Entry current, Entry next) {
        if (current == null) return next;
        return next.source() == Source.CREATOR ? next : current;
    }

    /** The scenes the film's shots use, in order, and the people in each: the scene's staged
     * characters plus every shot's own subject. Products and narrators are not dressed. */
    Film film(UUID projectId) {
        Script script = scriptRepository.findByProjectId(projectId).orElse(null);
        if (script == null) return Film.EMPTY;
        List<ScriptCharacter> people = characterRepository.findByScriptId(script.getId()).stream()
                .filter(c -> c.getCharacterType() != CharacterType.PRODUCT && c.getCharacterType() != CharacterType.NARRATOR)
                .toList();
        Map<String, UUID> personIdByKey = people.stream()
                .collect(Collectors.toMap(ScriptCharacter::getCharacterKey, ScriptCharacter::getId, (a, b) -> a));
        Set<UUID> personIds = people.stream().map(ScriptCharacter::getId).collect(Collectors.toSet());
        List<Shot> shots = shotRepository.findByProjectIdOrderByShotNumberAsc(projectId);
        List<UUID> sceneIds = shots.stream().map(Shot::getScreenplaySceneId).filter(Objects::nonNull).distinct().toList();
        List<ScreenplayScene> scenes = sceneRepository.findAllById(sceneIds).stream()
                .sorted(java.util.Comparator.comparing(ScreenplayScene::getSceneNumber,
                        java.util.Comparator.nullsLast(Integer::compareTo)))
                .toList();
        Map<UUID, Set<UUID>> peopleByScene = new LinkedHashMap<>();
        for (ScreenplayScene scene : scenes) {
            Set<UUID> inScene = new LinkedHashSet<>();
            shots.stream().filter(s -> scene.getId().equals(s.getScreenplaySceneId()))
                    .map(s -> personIdByKey.get(s.getPrimaryCharacterKey())).filter(Objects::nonNull).forEach(inScene::add);
            sceneCharacterRepository.findByScreenplaySceneId(scene.getId()).stream()
                    .map(link -> link.getScriptCharacterId()).filter(personIds::contains).forEach(inScene::add);
            peopleByScene.put(scene.getId(), inScene);
        }
        return new Film(script, people, scenes, peopleByScene);
    }

    static Map<String, String> variables(Film film) {
        Map<UUID, ScriptCharacter> byId = film.people().stream().collect(Collectors.toMap(ScriptCharacter::getId, c -> c));
        String characters = film.people().stream()
                .map(c -> "- " + c.getCharacterKey() + " | " + c.getCharacterName() + " | "
                        // The description is often the actor's photo description, clothes included.
                        + joinPresent(c.getLook(), c.getVisualIdentity(), IdentityText.withoutWardrobe(c.getDescription())))
                .collect(Collectors.joining("\n"));
        String scenes = film.scenes().stream()
                .map(s -> java.util.stream.Stream.of(
                                "- Scene " + s.getSceneNumber(),
                                joinPresent(s.getLocation(), s.getTimeOfDay() == null ? null : s.getTimeOfDay().toString()),
                                joinPresent(s.getSummary(), s.getEmotionalPurpose()),
                                "people: " + film.peopleByScene().getOrDefault(s.getId(), Set.of()).stream()
                                        .map(id -> byId.get(id).getCharacterKey()).collect(Collectors.joining(", ")))
                        .filter(part -> !part.isEmpty())
                        .collect(Collectors.joining(" | ")))
                .collect(Collectors.joining("\n"));
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("story", film.script().getLogline() == null ? "" : film.script().getLogline());
        variables.put("characters", characters);
        variables.put("scenes", scenes);
        return variables;
    }

    private static String joinPresent(String... parts) {
        return java.util.Arrays.stream(parts).filter(p -> !isBlank(p)).map(String::trim).collect(Collectors.joining(". "));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    record Film(Script script, List<ScriptCharacter> people, List<ScreenplayScene> scenes, Map<UUID, Set<UUID>> peopleByScene) {
        static final Film EMPTY = new Film(null, List.of(), List.of(), Map.of());
    }

    record PlanJson(List<SceneJson> scenes) {
    }

    record SceneJson(Integer scene, List<OutfitJson> wardrobe, List<String> details) {
    }

    record OutfitJson(String person, String outfit) {
    }
}
