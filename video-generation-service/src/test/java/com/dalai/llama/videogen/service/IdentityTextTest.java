package com.dalai.llama.videogen.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The haldi shot's video prompt said "Priya ... wearing a cream button-down shirt" because the
 * actor's library description -- written from the actor's own photo -- was the identity line. */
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
    void keepsWhoThePersonIsButNotWhatTheyWoreInTheirPhoto() {
        assertThat(IdentityText.withoutWardrobe(ACTOR))
                .contains("around 28 years old", "oval face", "softly wavy", "calm confidence")
                .doesNotContainIgnoringCase("shirt")
                .doesNotContainIgnoringCase("jeans")
                .doesNotContainIgnoringCase("earrings")
                .doesNotContainIgnoringCase("wardrobe");
    }

    @Test
    void nothingOrOnlyClothingLeavesNothing() {
        assertThat(IdentityText.withoutWardrobe(null)).isNull();
        assertThat(IdentityText.withoutWardrobe(" ")).isNull();
        assertThat(IdentityText.withoutWardrobe("He wears a white kurta.")).isNull();
    }
}
