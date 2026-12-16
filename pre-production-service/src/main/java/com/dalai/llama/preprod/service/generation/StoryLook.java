package com.dalai.llama.preprod.service.generation;

import java.util.List;

/** What a production still needs beyond the shot itself: the story it belongs to, the moment of the
 * scene it is in, what each person wears in that scene, and the details the moment calls for.
 * Without it a still knew only the shot's action and a face photo, so the model dressed people from
 * the photo (an actor's casual shirt at a wedding) or invented an outfit per shot, and nothing knew
 * that a haldi means simple yellow clothes and no jewellery.
 *
 * <p>Wardrobe and details come from the film's scene plan ({@code SceneLookService}); anything the
 * creator set wins over it. */
public record StoryLook(String storyLine, String moment, String details, List<CharacterLook> characters) {

    public static final StoryLook NONE = new StoryLook(null, null, null, List.of());

    public StoryLook {
        characters = characters == null ? List.of() : List.copyOf(characters);
    }

    /** {@code inShot} marks the shot's own subject; the others are the scene's other people. */
    public record CharacterLook(String name, String wardrobe, boolean inShot) {
    }

    boolean isEmpty() {
        return isBlank(storyLine) && isBlank(moment) && isBlank(details)
                && characters.stream().allMatch(c -> isBlank(c.wardrobe()));
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
