package com.dalai.llama.videogen.service;

import com.dalai.llama.videogen.dto.shotcontext.Character;
import com.dalai.llama.videogen.dto.shotcontext.ShotContext;
import com.dalai.llama.videogen.service.dialoguefit.DialogueAudioIndex;
import com.dalai.llama.videogen.service.preproduction.PreProductionServiceClient;
import com.dalai.llama.videogen.service.preproduction.PreProductionViews;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** The haldi shot's video prompt dressed the bride in the actor's photo shirt and listed the crew's
 * lamp, bedsheet and foam core. The bundle is read from JSON, as pre-production sends it. */
class ShotContextWardrobeTest {

    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID SHOT = UUID.randomUUID();
    private static final UUID BRIDE = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();

    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    private final ShotContextAssemblyService service =
            new ShotContextAssemblyService(mock(PreProductionServiceClient.class), mock(DialogueAudioIndex.class));

    private ShotContext assemble(String wardrobeJson) throws Exception {
        String bundle = """
                {"castAssignments": [{"id": "%1$s", "scriptCharacterId": "%2$s", "castProfileId": "%3$s",
                                      "wardrobeNote": "film-wide note"}],
                 "castProfiles": [{"id": "%3$s", "displayName": "Priya", "faceRefBucket": "media", "faceRefObjectKey": "faces/priya",
                                   "description": "%4$s", "age": 28, "gender": "female"}],
                 "shots": [{"shot": {"id": "%5$s", "shotRef": "S1", "primaryCharacterKey": "bride",
                                     "cast": {"characterKey": "bride", "castProfileId": "%3$s"}},
                            "lightingPlan": {"cinematicIntent": "A warm, low-contrast, ethereal glow on skin and haldi paste.",
                                             "keyLightGear": "warm LED desk lamp diffused through a stretched white cotton bedsheet",
                                             "negFillGear": "white foam core board"}
                            %6$s}]}
                """.formatted(UUID.randomUUID(), BRIDE, ACTOR, IdentityTextTest.ACTOR.replace("\"", "\\\""), SHOT, wardrobeJson);
        PreProductionViews.PrepareBundleView view = json.readValue(bundle, PreProductionViews.PrepareBundleView.class);
        return service.assembleFromBundle(UUID.randomUUID(), PROJECT, SHOT, null, view, DialogueAudioIndex.Index.empty())
                .shotContext();
    }

    @Test
    void thePersonWearsTheScenesOutfitNotTheActorsPhotoShirt() throws Exception {
        ShotContext context = assemble(", \"wardrobe\": [{\"scriptCharacterId\": \"" + BRIDE + "\", \"characterName\": \"Priya\", "
                + "\"outfit\": \"old yellow cotton saree, hair loose, no jewellery\"}]");

        Character bride = context.characters().get(0);
        assertThat(bride.wardrobeNote()).isEqualTo("old yellow cotton saree, hair loose, no jewellery");
        assertThat(bride.description()).contains("oval face").doesNotContainIgnoringCase("shirt").doesNotContainIgnoringCase("jeans");
    }

    @Test
    void anOutfitGivenOnlyAsAPhotoLeavesTheWordsToTheFrame() throws Exception {
        ShotContext context = assemble(", \"wardrobe\": [{\"scriptCharacterId\": \"" + BRIDE + "\", \"characterName\": \"Priya\", \"outfit\": null}]");

        assertThat(context.characters().get(0).wardrobeNote()).isNull();
    }

    @Test
    void anOlderPreProductionWithoutSceneWardrobeKeepsTheFilmWideNote() throws Exception {
        assertThat(assemble("").characters().get(0).wardrobeNote()).isEqualTo("film-wide note");
    }

    @Test
    void theVideoGetsTheLightsLookNeverTheCrewsEquipment() throws Exception {
        ShotContext context = assemble("");

        assertThat(context.lighting().keyLightNote()).isEqualTo("A warm, low-contrast, ethereal glow on skin and haldi paste.");
        assertThat(json.writeValueAsString(context))
                .doesNotContain("desk lamp").doesNotContain("bedsheet").doesNotContain("foam core");
    }
}
