package com.dalai.llama.preprod.service.generation;

import com.dalai.llama.preprod.domain.ShotType;
import com.dalai.llama.preprod.domain.entity.CastProfile;
import com.dalai.llama.preprod.domain.entity.Shot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The bride of a wedding film came out in a white shirt and jeans at her mehndi because her actor's
 * library description -- written from the actor's own photo -- was pasted into every still. */
class IdentityTextTest {

    /** The live description of the actor cast as the bride, verbatim. */
    static final String ACTOR = "A modern Indian woman around 28 years old with a slim, naturally fit build and medium "
            + "warm-brown complexion. She has an oval face, expressive dark-brown almond-shaped eyes, defined natural "
            + "eyebrows, a straight nose, and a warm, confident smile. Her long dark-brown hair is softly wavy, "
            + "side-parted, and usually falls over one shoulder. She wears subtle natural makeup and small gold hoop "
            + "earrings.  Her wardrobe is contemporary and understated: a loose ivory/cream button-down shirt with "
            + "rolled sleeves, tucked into blue jeans. Her personality feels **intelligent, approachable, observant and "
            + "trustworthy**, with calm confidence rather than a polished influencer aesthetic.  ";

    @Test
    void keepsTheFaceBuildAndHairButNotWhatTheActorWoreInTheirPhoto() {
        String identity = IdentityText.withoutWardrobe(ACTOR);

        assertThat(identity)
                .contains("around 28 years old", "oval face", "softly wavy", "calm confidence")
                .doesNotContainIgnoringCase("shirt")
                .doesNotContainIgnoringCase("jeans")
                .doesNotContainIgnoringCase("earrings")
                .doesNotContainIgnoringCase("wardrobe");
    }

    @Test
    void nothingOrOnlyClothingLeavesNothing() {
        assertThat(IdentityText.withoutWardrobe(null)).isNull();
        assertThat(IdentityText.withoutWardrobe("  ")).isNull();
        assertThat(IdentityText.withoutWardrobe("She wears a red kurta.")).isNull();
    }

    @Test
    void theStillsIdentityBlockNoLongerDressesTheBrideInTheActorsShirt() {
        CastProfile actor = new CastProfile();
        actor.setGender("female");
        actor.setDescription(ACTOR);
        Shot shot = new Shot();
        shot.setShotType(ShotType.ACTION);
        shot.setAction("The bride shows the dry crimson mehndi on her palms.");

        String prompt = ShotImagePromptBuilder.buildProductionPrompt(shot, actor, null, null, List.of(), null,
                PromptInputs.RAW, new StoryLook(null, null, null,
                        List.of(new StoryLook.CharacterLook("Priya", "red silk bridal saree with gold zari", true))));

        assertThat(prompt)
                .contains("oval face")
                .contains("- Priya (this shot): red silk bridal saree with gold zari")
                .doesNotContainIgnoringCase("button-down")
                .doesNotContainIgnoringCase("jeans");
    }
}
