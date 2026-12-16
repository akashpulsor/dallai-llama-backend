package com.dalai.llama.preprod.service.generation;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A creator's outfit photo reaches the still as the last attached images, named in that order. */
class StoryLookOutfitPhotoTest {

    private final StoryLook haldi = new StoryLook("A wedding told through its rituals.", "Haldi", null, List.of(
            new StoryLook.CharacterLook(UUID.randomUUID(), "Priya", null, true, "media", "outfits/priya"),
            new StoryLook.CharacterLook(UUID.randomUUID(), "Uma", "green silk saree", false, null, null),
            new StoryLook.CharacterLook(UUID.randomUUID(), "Ravi", "white kurta", false, "media", "outfits/ravi")));

    @Test
    void theOutfitPhotosAreNamedInTheOrderTheyAreAttached() {
        StringBuilder sb = new StringBuilder();
        ShotImagePromptBuilder.appendStoryLook(sb, haldi, true, true);

        assertThat(haldi.withOutfitPhotos()).extracting(StoryLook.CharacterLook::name).containsExactly("Priya", "Ravi");
        assertThat(sb.toString())
                .contains("The last 2 attached images are outfit photos, in this order: Priya, Ravi. Dress each of them exactly in the outfit shown")
                .contains("- Uma: green silk saree")
                .contains("never the person, face, pose or background in it")
                .contains("Take only the face from each face reference photo.");
    }

    @Test
    void aPersonDressedOnlyByPhotoIsNotGivenWordsThatCouldDisagreeWithIt() {
        StringBuilder sb = new StringBuilder();
        ShotImagePromptBuilder.appendStoryLook(sb, haldi, true, true);

        assertThat(sb.toString()).doesNotContain("- Priya");
    }

    @Test
    void withNoPhotoAttachedThePromptNeverMentionsOne() {
        StringBuilder sb = new StringBuilder();
        ShotImagePromptBuilder.appendStoryLook(sb, haldi, false, false);

        assertThat(sb.toString()).doesNotContain("outfit photo");
    }

    @Test
    void oneOutfitPhoto() {
        StoryLook one = new StoryLook(null, null, null, List.of(
                new StoryLook.CharacterLook(UUID.randomUUID(), "Priya", null, true, "media", "outfits/priya")));
        StringBuilder sb = new StringBuilder();
        ShotImagePromptBuilder.appendStoryLook(sb, one, true, true);

        assertThat(sb.toString()).contains("The last attached image is an outfit photo for Priya. Dress that person exactly in the outfit shown");
    }
}
