package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

import java.util.List;

/** Words appear one after another, as if typed. Set from the left edge, so the line grows to the
 * right instead of shuffling about its centre as each word lands. */
@Component
public class TypewriterCaptionLook implements CaptionLook {

    static final int WORDS_PER_CHUNK = 5;

    @Override
    public CaptionStyle style() {
        return CaptionStyle.TYPEWRITER;
    }

    @Override
    public CaptionFont defaultFont() {
        return CaptionFont.BEBAS_NEUE;
    }

    @Override
    public AssStyle assStyle(int width, int height) {
        return new AssStyle(Math.round(Math.min(width, height) * 0.065f), "&H00FFFFFF", "&H00FFFFFF", "&H00000000",
                "&H64000000", 1, 3, 2, 1, Math.round(width * 0.08f), Math.round(height * 0.24f));
    }

    @Override
    public void appendEvents(StringBuilder ass, TimedCaption caption, CaptionFont font, String styleName, String entry) {
        List<String> words = AssText.words(caption.text(), false, font);
        double perWord = AssText.perWord(caption, words.size());
        int index = 0;
        for (List<String> chunk : AssText.chunks(words, WORDS_PER_CHUNK)) {
            double chunkEnd = caption.startSeconds() + (index + chunk.size()) * perWord;
            for (int typed = 1; typed <= chunk.size(); typed++, index++) {
                double start = caption.startSeconds() + index * perWord;
                double end = typed == chunk.size() ? chunkEnd : start + perWord;
                // Typing is its own movement; a chosen entrance brings the run's first word in.
                ass.append(AssText.event(styleName, start, end, (typed == 1 ? entry : "") + String.join(" ", chunk.subList(0, typed))));
            }
        }
    }
}
