package com.dalai.llama.videogen.service;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** An actor's library description is written from their photo, so it describes what they happened
 * to wear in it ("a loose ivory button-down shirt tucked into blue jeans", "small gold hoop
 * earrings"). Pasted into a shot's video prompt as the person's identity, that sentence told the
 * model the bride wears a cream shirt at her own haldi -- against the production frame it starts
 * from. Identity is the face, build, hair and age; clothing belongs to the shot.
 *
 * <p>Same rule as pre-production's IdentityText (image prompts); the services share no code. */
final class IdentityText {

    private static final Pattern CLOTHING = Pattern.compile(
            "\\b(wardrobe|outfit|attire|dress(ed|es)?|wear(s|ing)?|clothes|clothing|shirt|t-shirt|tee|blouse|top|jeans|"
                    + "trousers|pants|shorts|skirt|jacket|blazer|coat|hoodie|sweater|kurta|kurti|saree|sari|lehenga|"
                    + "dupatta|sherwani|suit|uniform|shoes|sneakers|sandals|heels|jewell?ery|earrings?|necklace|"
                    + "bangles?|bracelets?|rings?|hoops?)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+");

    private IdentityText() {
    }

    /** {@code description} without its sentences about clothing or jewellery; null when nothing is left. */
    static String withoutWardrobe(String description) {
        if (description == null || description.isBlank()) return null;
        String kept = Arrays.stream(SENTENCE_END.split(description.replace('\n', ' ').trim()))
                .map(String::trim)
                .filter(sentence -> !sentence.isEmpty() && !CLOTHING.matcher(sentence).find())
                .collect(Collectors.joining(" "));
        return kept.isBlank() ? null : kept;
    }
}
