package com.dalai.llama.preprod.service;

import com.dalai.llama.preprod.domain.CharacterType;
import com.dalai.llama.preprod.domain.entity.CastAssignment;
import com.dalai.llama.preprod.domain.entity.ScreenplaySceneCharacter;
import com.dalai.llama.preprod.domain.entity.Script;
import com.dalai.llama.preprod.domain.entity.ScriptCharacter;
import com.dalai.llama.preprod.domain.entity.Shot;
import com.dalai.llama.preprod.repository.CameraPlanRepository;
import com.dalai.llama.preprod.repository.CastAssignmentRepository;
import com.dalai.llama.preprod.repository.CastProfileRepository;
import com.dalai.llama.preprod.repository.LightingPlanRepository;
import com.dalai.llama.preprod.repository.MotionGraphicPlanRepository;
import com.dalai.llama.preprod.repository.ScreenplaySceneCharacterRepository;
import com.dalai.llama.preprod.repository.ScriptCharacterRepository;
import com.dalai.llama.preprod.repository.ScriptRepository;
import com.dalai.llama.preprod.repository.ShotImageRepository;
import com.dalai.llama.preprod.repository.ShotProductReferenceRepository;
import com.dalai.llama.preprod.repository.ShotRepository;
import com.dalai.llama.preprod.service.continuity.StepContinuityService;
import com.dalai.llama.preprod.service.creativedirection.CreativeDirectionContextService;
import com.dalai.llama.preprod.service.generation.StoryLook;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.minio.MinioClient;
import org.junit.jupiter.api.Test;

import com.dalai.llama.preprod.domain.entity.SceneLook.Source;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** A wedding film's stills drifted: the bride in a saree in one shot and a white shirt in the next,
 * because the image prompt never carried the story or how anyone was dressed. */
class ShotImageServiceStoryLookTest {

    private final UUID projectId = UUID.randomUUID();
    private final UUID sceneId = UUID.randomUUID();
    private final ScriptRepository scripts = mock(ScriptRepository.class);
    private final ScriptCharacterRepository characters = mock(ScriptCharacterRepository.class);
    private final ScreenplaySceneCharacterRepository sceneCharacters = mock(ScreenplaySceneCharacterRepository.class);
    private final CastAssignmentRepository assignments = mock(CastAssignmentRepository.class);
    private final SceneLookService sceneLooks = mock(SceneLookService.class);
    private final ShotImageService service = new ShotImageService(
            mock(ShotRepository.class), scripts, characters, sceneCharacters, assignments,
            mock(CastProfileRepository.class), mock(ShotImageRepository.class), mock(ShotProductReferenceRepository.class),
            mock(LightingPlanRepository.class), mock(CameraPlanRepository.class), mock(MotionGraphicPlanRepository.class),
            mock(LlmGatewayClient.class), mock(MediaAssetService.class), mock(GenerationThoughtService.class),
            mock(ShotImageDescriptionService.class), mock(MinioClient.class), mock(MinioClient.class), new ObjectMapper(),
            "storyboards", "shots", "gemini-image", "gemini-image", "flux-schnell", "gemini-image-lite", "gemini-text",
            mock(CreativeDirectionContextService.class), mock(StepContinuityService.class), sceneLooks);

    private final ScriptCharacter bride = character("bride", "Priya", "wearing rich traditional bridal attire", CharacterType.HUMAN);
    private final ScriptCharacter mother = character("mother", "Sunita", "wearing an elegant silk saree", CharacterType.HUMAN);
    private final ScriptCharacter aunt = character("aunt", "Kamla", "a green Banarasi saree", CharacterType.HUMAN);
    private final ScriptCharacter narrator = character("narrator", "Narrator", "unseen", CharacterType.NARRATOR);

    {
        Script script = new Script();
        script.setId(UUID.randomUUID());
        script.setLogline("A sensory journey through an Indian wedding to the vidaai.");
        given(scripts.findByProjectId(projectId)).willReturn(Optional.of(script));
        given(characters.findByScriptId(script.getId())).willReturn(List.of(bride, mother, aunt, narrator));
        given(sceneCharacters.findByScreenplaySceneId(sceneId)).willReturn(List.of(link(mother), link(narrator)));
        given(assignments.findByProjectId(projectId)).willReturn(List.of());
        given(sceneLooks.forShot(any(), any())).willReturn(new SceneLookService.ScenePlan(
                "Mehndi: the bride's palms are painted.",
                Map.of(bride.getId(), new SceneLookService.Entry("old yellow cotton saree, no jewellery", Source.PLANNED)),
                new SceneLookService.Entry("henna drying on her palms; no jewellery", Source.PLANNED)));
    }

    @Test
    void theShotCarriesTheStoryTheMomentAndTheScenesPlannedLook() {
        StoryLook look = service.storyLookFor(UUID.randomUUID(), shot("bride"));

        assertThat(look.storyLine()).isEqualTo("A sensory journey through an Indian wedding to the vidaai.");
        assertThat(look.moment()).isEqualTo("Mehndi: the bride's palms are painted.");
        assertThat(look.details()).isEqualTo("henna drying on her palms; no jewellery");
        // The bride is dressed by the plan; the mother has no planned outfit, so the script's look stands.
        assertThat(look.characters())
                .extracting(StoryLook.CharacterLook::name, StoryLook.CharacterLook::wardrobe, StoryLook.CharacterLook::inShot)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Priya", "old yellow cotton saree, no jewellery", true),
                        org.assertj.core.groups.Tuple.tuple("Sunita", "wearing an elegant silk saree", false));
    }

    @Test
    void aWardrobeTheCreatorSetForTheFilmWinsOverThePlan() {
        CastAssignment assignment = new CastAssignment();
        assignment.setScriptCharacterId(bride.getId());
        assignment.setWardrobeNote("red Banarasi lehenga with gold zari, maang tikka");
        given(assignments.findByProjectId(projectId)).willReturn(List.of(assignment));

        StoryLook look = service.storyLookFor(UUID.randomUUID(), shot("bride"));

        assertThat(look.characters().get(0).wardrobe()).isEqualTo("red Banarasi lehenga with gold zari, maang tikka");
    }

    @Test
    void noScriptMeansNothingIsAdded() {
        given(scripts.findByProjectId(projectId)).willReturn(Optional.empty());
        assertThat(service.storyLookFor(UUID.randomUUID(), shot("bride"))).isEqualTo(StoryLook.NONE);
    }

    private Shot shot(String characterKey) {
        Shot shot = new Shot();
        shot.setId(UUID.randomUUID());
        shot.setProjectId(projectId);
        shot.setScreenplaySceneId(sceneId);
        shot.setPrimaryCharacterKey(characterKey);
        return shot;
    }

    private static ScriptCharacter character(String key, String name, String look, CharacterType type) {
        ScriptCharacter character = new ScriptCharacter();
        character.setId(UUID.randomUUID());
        character.setCharacterKey(key);
        character.setCharacterName(name);
        character.setLook(look);
        character.setCharacterType(type);
        return character;
    }

    private ScreenplaySceneCharacter link(ScriptCharacter character) {
        ScreenplaySceneCharacter link = new ScreenplaySceneCharacter();
        link.setScreenplaySceneId(sceneId);
        link.setScriptCharacterId(character.getId());
        return link;
    }
}
