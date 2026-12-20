package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The Reels / Shorts look: big bold capitals with a heavy outline, never more than three
 * words on screen, and the word being said popped -- yellow and a little larger -- so the eye
 * follows the line as it is spoken. Sits in the lower third, above the app's own buttons.
 */
@Component
public class ReelCaptionLook implements CaptionLook {

    static final int WORDS_PER_CHUNK = 3;
    private static final String HIGHLIGHT = "{\\c&H00D7FF&\\fscx112\\fscy112}";
    // A bare \\c puts the words back in the style's own colour (white, or the one the line was given).
    private static final String NORMAL = "{\\c\\fscx100\\fscy100}";
    private static final String OWN_ENTRANCE = "{\\fad(80,0)}";

    /** Tags that mark the word being said; {@link #normal()} undoes them for the words after it. */
    String highlight() {
        return HIGHLIGHT;
    }

    String normal() {
        return NORMAL;
    }

    @Override
    public CaptionStyle style() {
        return CaptionStyle.REEL;
    }

    @Override
    public CaptionFont defaultFont() {
        return CaptionFont.POPPINS;
    }

    @Override
    public AssStyle assStyle(int width, int height) {
        return new AssStyle(Math.round(Math.min(width, height) * 0.072f), "&H00FFFFFF", "&H00FFFFFF", "&H00000000",
                "&H64000000", 1, 6, 3, 2, Math.round(width * 0.07f), Math.round(height * 0.25f));
    }

    @Override
    public void appendEvents(StringBuilder ass, TimedCaption caption, CaptionFont font, String styleName, String entry) {
        String enter = entry.isEmpty() ? OWN_ENTRANCE : entry;
        List<String> words = AssText.words(caption.text(), true, font);
        double perWord = AssText.perWord(caption, words.size());
        int index = 0;
        for (List<String> chunk : AssText.chunks(words, WORDS_PER_CHUNK)) {
            for (int spoken = 0; spoken < chunk.size(); spoken++, index++) {
                double start = caption.startSeconds() + index * perWord;
                ass.append(AssText.event(styleName, start, start + perWord,
                        (spoken == 0 ? enter : "") + highlighted(chunk, spoken)));
            }
        }
    }

    private String highlighted(List<String> chunk, int spoken) {
        List<String> parts = new ArrayList<>(chunk.size());
        for (int i = 0; i < chunk.size(); i++) {
            parts.add(i == spoken ? highlight() + chunk.get(i) + normal() : chunk.get(i));
        }
        return String.join(" ", parts);
    }
}
