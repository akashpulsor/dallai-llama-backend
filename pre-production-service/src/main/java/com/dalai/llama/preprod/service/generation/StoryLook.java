package com.dalai.llama.preprod.service.generation;

import java.util.List;
import java.util.UUID;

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

    /** {@code inShot} marks the shot's own subject; the others are the scene's other people.
     * {@code outfitBucket}/{@code outfitObjectKey} locate the creator's outfit photo for this person
     * in this scene, when there is one. */
    public record CharacterLook(UUID characterId, String name, String wardrobe, boolean inShot,
                                String outfitBucket, String outfitObjectKey) {

        public CharacterLook(String name, String wardrobe, boolean inShot) {
            this(null, name, wardrobe, inShot, null, null);
        }

        public boolean hasOutfitPhoto() {
            return !isBlank(outfitBucket) && !isBlank(outfitObjectKey);
        }
    }

    /** The people with an outfit photo, in the order their photos are attached. */
    public List<CharacterLook> withOutfitPhotos() {
        return characters.stream().filter(CharacterLook::hasOutfitPhoto).toList();
    }

    boolean isEmpty() {
        return isBlank(storyLine) && isBlank(moment) && isBlank(details)
                && characters.stream().allMatch(c -> isBlank(c.wardrobe()) && !c.hasOutfitPhoto());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
