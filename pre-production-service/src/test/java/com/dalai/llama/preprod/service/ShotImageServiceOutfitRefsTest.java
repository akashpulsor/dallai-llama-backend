package com.dalai.llama.preprod.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Outfit photos ride last on every retry attempt, since the prompt counts them from the end. */
class ShotImageServiceOutfitRefsTest {

    @Test
    void outfitsAreAlwaysTheLastAttachedImages() {
        for (int attempt = 1; attempt <= 3; attempt++) {
            List<String> refs = ShotImageService.withOutfits(
                    ShotImageService.identityRefsForAttempt(attempt, "current", false, "face", List.of("second-face"), "product"),
                    List.of("outfit-priya", "outfit-ravi"));
            assertThat(refs).endsWith("outfit-priya", "outfit-ravi");
        }
    }

    @Test
    void anOutfitThatCouldNotBeReadIsSkippedAndNoOutfitsChangesNothing() {
        assertThat(ShotImageService.withOutfits(List.of("face"), java.util.Arrays.asList("outfit", null))).containsExactly("face", "outfit");
        assertThat(ShotImageService.withOutfits(List.of("face"), List.of())).containsExactly("face");
        assertThat(ShotImageService.withOutfits(null, List.of("outfit"))).containsExactly("outfit");
    }
}
