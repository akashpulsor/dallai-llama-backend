package com.dalai.llama.preprod.service;

import com.dalai.llama.preprod.domain.CharacterType;
import com.dalai.llama.preprod.domain.entity.Project;
import com.dalai.llama.preprod.domain.entity.SceneLook;
import com.dalai.llama.preprod.domain.entity.SceneLook.Source;
import com.dalai.llama.preprod.domain.entity.ScreenplayScene;
import com.dalai.llama.preprod.domain.entity.ScreenplaySceneCharacter;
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
import com.dalai.llama.preprod.service.SceneLookService.Entry;
import com.dalai.llama.preprod.service.SceneLookService.ScenePlan;
import com.dalai.llama.preprod.service.generation.StoryLook;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatRequest;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** A wedding film plans each scene's look once: the haldi without jewellery, the pheras in bridal
 * finery, the same outfit through one ceremony -- and a creator's own word always wins. */
class SceneLookServiceTest {

    private final UUID tenantId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final ShotRepository shots = mock(ShotRepository.class);
    private final ScreenplaySceneRepository scenes = mock(ScreenplaySceneRepository.class);
    private final ScreenplaySceneCharacterRepository sceneCharacters = mock(ScreenplaySceneCharacterRepository.class);
    private final ScriptRepository scripts = mock(ScriptRepository.class);
    private final ScriptCharacterRepository characters = mock(ScriptCharacterRepository.class);
    private final ProjectRepository projects = mock(ProjectRepository.class);
    private final LlmGatewayClient gateway = mock(LlmGatewayClient.class);
    private final InMemorySceneLooks store = new InMemorySceneLooks();
    private final SceneLookService service = new SceneLookService(projects, shots, scenes, sceneCharacters, scripts,
            characters, store.repository, gateway, new ObjectMapper(), mock(PlatformTransactionManager.class), "gemini-text");

    private final ScriptCharacter bride = person("bride", "Priya", "wearing rich traditional bridal attire", CharacterType.HUMAN);
    private final ScriptCharacter mother = person("mother", "Uma", "wearing an elegant silk saree", CharacterType.HUMAN);
    private final ScriptCharacter narrator = person("narrator", "Narrator", null, CharacterType.NARRATOR);
    private final ScreenplayScene haldi = scene(1, "Haldi: the mother smears turmeric on the bride's cheek.");
    private final ScreenplayScene pheras = scene(2, "Pheras: the bride circles the sacred fire.");
    private final Shot haldiShot = shot(1, haldi, "bride");
    private final Shot pherasShot = shot(2, pheras, "bride");

    {
        Script script = new Script();
        script.setId(UUID.randomUUID());
        script.setLogline("A sensory journey through an Indian wedding to the vidaai.");
        given(scripts.findByProjectId(projectId)).willReturn(Optional.of(script));
        given(characters.findByScriptId(script.getId())).willReturn(List.of(bride, mother, narrator));
        given(shots.findByProjectIdOrderByShotNumberAsc(projectId)).willReturn(List.of(haldiShot, pherasShot));
        given(scenes.findAllById(any())).willReturn(List.of(pheras, haldi));
        given(sceneCharacters.findByScreenplaySceneId(haldi.getId())).willReturn(List.of(link(haldi, mother), link(haldi, narrator)));
        given(sceneCharacters.findByScreenplaySceneId(pheras.getId())).willReturn(List.of());
        given(projects.findByIdAndTenantId(projectId, tenantId)).willReturn(Optional.of(new Project()));
    }

    private static final String PLAN = """
            {"scenes": [
              {"scene": 1,
               "wardrobe": [{"person": "bride", "outfit": "old yellow cotton saree, hair loose, no jewellery"},
                            {"person": "mother", "outfit": "simple yellow cotton saree, no jewellery"},
                            {"person": "stranger", "outfit": "a tuxedo"}],
               "details": ["turmeric paste on cheeks and arms", "marigold decor", "no jewellery"]},
              {"scene": 2,
               "wardrobe": [{"person": "bride", "outfit": "red Banarasi silk saree, gold zari, pallu over her head, full gold bridal jewellery"},
                            {"person": "mother", "outfit": "not in this scene"}],
               "details": ["sacred fire", "red and gold mandap"]},
              {"scene": 9, "wardrobe": [{"person": "bride", "outfit": "nothing"}]}
            ]}""";

    @Test
    void eachSceneGetsItsOwnLookFromOnePlanOfTheWholeFilm() {
        plannerAnswers(PLAN);

        ScenePlan haldiLook = service.forShot(tenantId, haldiShot);
        ScenePlan pherasLook = service.forShot(tenantId, pherasShot);

        assertThat(haldiLook.moment()).isEqualTo("Haldi: the mother smears turmeric on the bride's cheek.");
        assertThat(haldiLook.wardrobe()).containsOnly(
                Map.entry(bride.getId(), new Entry("old yellow cotton saree, hair loose, no jewellery", Source.PLANNED)),
                Map.entry(mother.getId(), new Entry("simple yellow cotton saree, no jewellery", Source.PLANNED)));
        assertThat(haldiLook.details()).isEqualTo(new Entry("turmeric paste on cheeks and arms; marigold decor; no jewellery", Source.PLANNED));
        // The mother is not in the pheras scene, an unknown person and an unknown scene are dropped.
        assertThat(pherasLook.wardrobe()).containsOnlyKeys(bride.getId());
        assertThat(pherasLook.wardrobe().get(bride.getId()).value()).contains("full gold bridal jewellery");
        // One call planned the whole film; the second shot read the stored plan.
        verify(gateway, times(1)).chat(anyString(), anyString(), any());
    }

    @Test
    void thePlannerSeesTheStoryThePeopleAndEveryScenesPeopleButNoNarrator() {
        plannerAnswers(PLAN);
        service.forShot(tenantId, haldiShot);

        ArgumentCaptor<LlmGatewayChatRequest> request = ArgumentCaptor.forClass(LlmGatewayChatRequest.class);
        verify(gateway).chat(anyString(), anyString(), request.capture());
        assertThat(request.getValue().taskKey()).isEqualTo("PRE_PROD_SCENE_LOOK");
        assertThat(request.getValue().projectId()).isEqualTo(projectId);
        Map<String, String> variables = request.getValue().templateVariables();
        assertThat(variables.get("story")).isEqualTo("A sensory journey through an Indian wedding to the vidaai.");
        assertThat(variables.get("characters"))
                .isEqualTo("- bride | Priya | wearing rich traditional bridal attire\n- mother | Uma | wearing an elegant silk saree");
        assertThat(variables.get("scenes")).isEqualTo(
                "- Scene 1 | Haldi: the mother smears turmeric on the bride's cheek. | people: bride, mother\n"
                        + "- Scene 2 | Pheras: the bride circles the sacred fire. | people: bride");
    }

    @Test
    void aChangedStoryIsPlannedAgainButTheCreatorsOwnWordSurvives() {
        plannerAnswers(PLAN);
        service.forShot(tenantId, haldiShot);
        service.set(tenantId, projectId, haldi.getId(), bride.getId(), "my grandmother's yellow saree");

        haldi.setSummary("Haldi in the courtyard at dawn.");
        ScenePlan replanned = service.forShot(tenantId, haldiShot);

        verify(gateway, times(2)).chat(anyString(), anyString(), any());
        assertThat(replanned.moment()).isEqualTo("Haldi in the courtyard at dawn.");
        assertThat(replanned.wardrobe().get(bride.getId())).isEqualTo(new Entry("my grandmother's yellow saree", Source.CREATOR));
        assertThat(store.rows).filteredOn(r -> r.getSource() == Source.PLANNED).allMatch(r -> r.getInputHash() != null);
    }

    @Test
    void aBlankEntryHandsTheOutfitBackToThePlan() {
        plannerAnswers(PLAN);
        service.set(tenantId, projectId, haldi.getId(), bride.getId(), "my grandmother's yellow saree");
        service.set(tenantId, projectId, haldi.getId(), bride.getId(), "  ");

        assertThat(service.forShot(tenantId, haldiShot).wardrobe().get(bride.getId()).source()).isEqualTo(Source.PLANNED);
    }

    @Test
    void aFailedPlanNeverBlocksTheStill() {
        given(gateway.chat(anyString(), anyString(), any())).willThrow(new IllegalStateException("gateway down"));

        ScenePlan look = service.forShot(tenantId, haldiShot);

        assertThat(look.wardrobe()).isEmpty();
        assertThat(look.moment()).isEqualTo("Haldi: the mother smears turmeric on the bride's cheek.");
    }

    @Test
    void anotherTenantCannotReadOrWriteTheLook() {
        UUID stranger = UUID.randomUUID();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.view(stranger, projectId))
                .isInstanceOf(PreProductionException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.set(stranger, projectId, haldi.getId(), null, "x"))
                .isInstanceOf(PreProductionException.class);
    }

    @Test
    void outfitPriorityIsSceneByCreatorThenFilmNoteThenPlanThenScript() {
        UUID id = UUID.randomUUID();
        ScenePlan planned = new ScenePlan(null, Map.of(id, new Entry("planned", Source.PLANNED)), null);
        ScenePlan mine = new ScenePlan(null, Map.of(id, new Entry("mine", Source.CREATOR)), null);

        assertThat(SceneLookService.outfitFor(mine, id, "film note", "script")).isEqualTo("mine");
        assertThat(SceneLookService.outfitFor(planned, id, "film note", "script")).isEqualTo("film note");
        assertThat(SceneLookService.outfitFor(planned, id, null, "script")).isEqualTo("planned");
        assertThat(SceneLookService.outfitFor(ScenePlan.EMPTY, id, " ", "script")).isEqualTo("script");
        assertThat(SceneLookService.outfitFor(null, id, null, null)).isNull();
    }

    @Test
    void anOutfitPhotoDressesThePersonInThatSceneAndOutranksThePlan() {
        plannerAnswers(PLAN);
        SceneLookService.OutfitPhoto red = new SceneLookService.OutfitPhoto("media", "outfits/red-saree");

        assertThat(service.setOutfitPhoto(tenantId, projectId, haldi.getId(), bride.getId(), red)).isNull();

        ScenePlan haldiLook = service.forShot(tenantId, haldiShot);
        // A photo with no words: the photo is the outfit, so no planned words compete with it.
        assertThat(SceneLookService.outfitFor(haldiLook, bride.getId(), "film note", "script look")).isNull();
        List<StoryLook.CharacterLook> dressed = SceneLookService.dress(List.of(bride, mother, narrator),
                java.util.Set.of(mother.getId(), narrator.getId()), "bride", haldiLook, Map.of());
        assertThat(dressed).extracting(StoryLook.CharacterLook::name).containsExactly("Priya", "Uma");
        assertThat(dressed.get(0).hasOutfitPhoto()).isTrue();
        assertThat(dressed.get(0).outfitObjectKey()).isEqualTo("outfits/red-saree");
        assertThat(dressed.get(1).hasOutfitPhoto()).isFalse();
        assertThat(dressed.get(1).wardrobe()).isEqualTo("simple yellow cotton saree, no jewellery");
        // The pheras scene is untouched.
        assertThat(service.forShot(tenantId, pherasShot).wardrobe().get(bride.getId()).source()).isEqualTo(Source.PLANNED);
    }

    @Test
    void replacingOrRemovingAPhotoHandsBackTheOldOneAndKeepsTheCreatorsWords() {
        plannerAnswers(PLAN);
        SceneLookService.OutfitPhoto first = new SceneLookService.OutfitPhoto("media", "outfits/first");
        SceneLookService.OutfitPhoto second = new SceneLookService.OutfitPhoto("media", "outfits/second");
        service.set(tenantId, projectId, haldi.getId(), bride.getId(), "the yellow saree from the photo, hair in a braid");
        service.setOutfitPhoto(tenantId, projectId, haldi.getId(), bride.getId(), first);

        assertThat(service.setOutfitPhoto(tenantId, projectId, haldi.getId(), bride.getId(), second)).isEqualTo(first);
        // Clearing the words keeps a row that still has a photo.
        service.set(tenantId, projectId, haldi.getId(), bride.getId(), " ");
        assertThat(creatorRows()).singleElement().satisfies(row -> {
            assertThat(row.getValue()).isNull();
            assertThat(row.getOutfitObjectKey()).isEqualTo("outfits/second");
        });
        // Removing the photo of a row with no words hands the person back to the plan.
        assertThat(service.setOutfitPhoto(tenantId, projectId, haldi.getId(), bride.getId(), null)).isEqualTo(second);
        assertThat(creatorRows()).isEmpty();
    }

    @Test
    void anOutfitPhotoIsForOnePersonInTheScene() {
        SceneLookService.OutfitPhoto photo = new SceneLookService.OutfitPhoto("media", "outfits/x");
        assertThatThrownBy(() -> service.setOutfitPhoto(tenantId, projectId, haldi.getId(), null, photo))
                .isInstanceOf(PreProductionException.class);
        // The mother is not in the pheras scene.
        assertThatThrownBy(() -> service.setOutfitPhoto(tenantId, projectId, pheras.getId(), mother.getId(), photo))
                .isInstanceOf(PreProductionException.class);
    }

    @Test
    void thePrepareWardrobeReadsWhatIsStoredAndNeverCallsThePlanner() {
        store.rows.add(SceneLook.builder().tenantId(tenantId).projectId(projectId).screenplaySceneId(haldi.getId())
                .scriptCharacterId(bride.getId()).value("yellow cotton saree, flowers in her hair").source(Source.CREATOR).build());

        Map<UUID, List<StoryLook.CharacterLook>> byShot = service.wardrobeByShot(projectId, Map.of(mother.getId(), "green silk saree"));

        assertThat(byShot.get(haldiShot.getId())).extracting(StoryLook.CharacterLook::name, StoryLook.CharacterLook::wardrobe)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Priya", "yellow cotton saree, flowers in her hair"),
                        org.assertj.core.groups.Tuple.tuple("Uma", "green silk saree"));
        assertThat(byShot.get(pherasShot.getId())).extracting(StoryLook.CharacterLook::wardrobe)
                .containsExactly("wearing rich traditional bridal attire");
        verify(gateway, times(0)).chat(anyString(), anyString(), any());
    }

    private List<SceneLook> creatorRows() {
        return store.rows.stream().filter(row -> row.getSource() == Source.CREATOR).toList();
    }

    private void plannerAnswers(String json) {
        given(gateway.chat(anyString(), anyString(), any())).willReturn(
                new LlmGatewayChatResponse(UUID.randomUUID(), "gemini-text", json, null, 1, "STOP"));
    }

    private ScriptCharacter person(String key, String name, String look, CharacterType type) {
        ScriptCharacter c = new ScriptCharacter();
        c.setId(UUID.randomUUID());
        c.setCharacterKey(key);
        c.setCharacterName(name);
        c.setLook(look);
        c.setCharacterType(type);
        return c;
    }

    private ScreenplayScene scene(int number, String summary) {
        ScreenplayScene s = new ScreenplayScene();
        s.setId(UUID.randomUUID());
        s.setSceneNumber(number);
        s.setSummary(summary);
        return s;
    }

    private Shot shot(int number, ScreenplayScene scene, String characterKey) {
        Shot s = new Shot();
        s.setId(UUID.randomUUID());
        s.setProjectId(projectId);
        s.setShotNumber(number);
        s.setScreenplaySceneId(scene.getId());
        s.setPrimaryCharacterKey(characterKey);
        return s;
    }

    private ScreenplaySceneCharacter link(ScreenplayScene scene, ScriptCharacter character) {
        ScreenplaySceneCharacter l = new ScreenplaySceneCharacter();
        l.setScreenplaySceneId(scene.getId());
        l.setScriptCharacterId(character.getId());
        return l;
    }

    /** scene_look as a list, so the service's reads see its own writes. */
    private static final class InMemorySceneLooks {
        final List<SceneLook> rows = new ArrayList<>();
        final SceneLookRepository repository = mock(SceneLookRepository.class);

        @SuppressWarnings("unchecked")
        InMemorySceneLooks() {
            given(repository.findByProjectId(any())).willAnswer(inv -> rows.stream()
                    .filter(r -> r.getProjectId().equals(inv.getArgument(0))).toList());
            given(repository.save(any(SceneLook.class))).willAnswer(inv -> {
                SceneLook row = inv.getArgument(0);
                if (!rows.contains(row)) rows.add(row);
                return row;
            });
            given(repository.saveAll(any())).willAnswer(inv -> {
                rows.addAll((Collection<SceneLook>) inv.getArgument(0));
                return inv.getArgument(0);
            });
            org.mockito.BDDMockito.willAnswer(inv -> {
                rows.removeAll((Collection<SceneLook>) inv.getArgument(0));
                return null;
            }).given(repository).deleteAll(any(Iterable.class));
            org.mockito.BDDMockito.willAnswer(inv -> {
                rows.remove((SceneLook) inv.getArgument(0));
                return null;
            }).given(repository).delete(any(SceneLook.class));
        }
    }
}
