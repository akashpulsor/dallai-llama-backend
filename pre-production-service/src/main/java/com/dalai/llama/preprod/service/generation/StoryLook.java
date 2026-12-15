package com.dalai.llama.preprod.service.generation;

import java.util.List;

/** What every production still of a film shares beyond the shot itself: the story it belongs to
 * and how each character is dressed. Without it a still knew only the shot's action and, at most,
 * a face photo, so the model dressed people from the photo (an actor's casual shirt at a wedding)
 * or invented a new outfit per shot.
 *
 * <p>{@code storyLine} is the script's logline. Each {@link CharacterLook} carries the wardrobe a
 * creator set on the cast assignment when there is one (supervised), else the look the script
 * wrote for the character from the brief. */
public record StoryLook(String storyLine, List<CharacterLook> characters) {

    public static final StoryLook NONE = new StoryLook(null, List.of());

    public StoryLook {
        characters = characters == null ? List.of() : List.copyOf(characters);
    }

    /** {@code inShot} marks the shot's own subject; the others are the scene's other people. */
    public record CharacterLook(String name, String wardrobe, boolean inShot) {
    }

    boolean isEmpty() {
        return (storyLine == null || storyLine.isBlank())
                && characters.stream().noneMatch(c -> c.wardrobe() != null && !c.wardrobe().isBlank());
    }
}
