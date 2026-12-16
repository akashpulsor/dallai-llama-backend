package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Instagram Reels / Shorts caption look.
 *
 * <p>Big bold capitals with a heavy outline and drop shadow, never more than three words on screen,
 * and the word being said popped -- yellow and a little larger -- so the eye follows the line as it
 * is spoken. Sits in the lower third, above where the app draws its own buttons and caption.
 *
 * <p>Words are timed by sharing each line's span evenly by word. There is no word-level timing to
 * hand for a written line; for a spoken one, even sharing is close enough at three words a chunk.
 */
@Component
public class ReelCaptionRenderer implements CaptionRenderer {

    static final int WORDS_PER_CHUNK = 3;
    private static final String HIGHLIGHT = "{\\c&H00D7FF&\\fscx112\\fscy112}";
    private static final String NORMAL = "{\\c&HFFFFFF&\\fscx100\\fscy100}";

    @Override
    public CaptionStyle style() {
        return CaptionStyle.REEL;
    }

    @Override
    public String render(List<TimedCaption> captions, int width, int height) {
        int fontSize = Math.round(Math.min(width, height) * 0.072f);
        int marginV = Math.round(height * 0.25f);
        int marginH = Math.round(width * 0.07f);
        StringBuilder ass = new StringBuilder()
                .append("[Script Info]\nScriptType: v4.00+\n")
                .append("PlayResX: ").append(width).append('\n')
                .append("PlayResY: ").append(height).append('\n')
                .append("WrapStyle: 0\nScaledBorderAndShadow: yes\n\n")
                .append("[V4+ Styles]\n")
                .append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, ")
                .append("Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, ")
                .append("Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
                .append("Style: Reel,DejaVu Sans,").append(fontSize)
                .append(",&H00FFFFFF,&H00FFFFFF,&H00000000,&H64000000,-1,0,0,0,100,100,0,0,1,6,3,2,")
                .append(marginH).append(',').append(marginH).append(',').append(marginV).append(",1\n\n")
                .append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");
        for (TimedCaption caption : captions) {
            appendLine(ass, caption);
        }
        return ass.toString();
    }

    private static void appendLine(StringBuilder ass, TimedCaption caption) {
        List<String> words = words(caption.text());
        if (words.isEmpty()) {
            return;
        }
        double perWord = caption.seconds() / words.size();
        for (int chunkStart = 0; chunkStart < words.size(); chunkStart += WORDS_PER_CHUNK) {
            List<String> chunk = words.subList(chunkStart, Math.min(words.size(), chunkStart + WORDS_PER_CHUNK));
            for (int spoken = 0; spoken < chunk.size(); spoken++) {
                double start = caption.startSeconds() + (chunkStart + spoken) * perWord;
                ass.append("Dialogue: 0,").append(clock(start)).append(',').append(clock(start + perWord))
                        .append(",Reel,,0,0,0,,").append(spoken == 0 ? "{\\fad(80,0)}" : "")
                        .append(highlighted(chunk, spoken)).append('\n');
            }
        }
    }

    private static String highlighted(List<String> chunk, int spoken) {
        List<String> parts = new ArrayList<>(chunk.size());
        for (int i = 0; i < chunk.size(); i++) {
            parts.add(i == spoken ? HIGHLIGHT + chunk.get(i) + NORMAL : chunk.get(i));
        }
        return String.join(" ", parts);
    }

    /** Capitals, with the characters ASS treats as markup taken out of the creator's text. */
    static List<String> words(String text) {
        String clean = text.replace('{', ' ').replace('}', ' ').replace('\\', ' ').toUpperCase(Locale.ROOT);
        return List.of(clean.trim().split("\\s+")).stream().filter(word -> !word.isEmpty()).toList();
    }

    /** ASS clock: h:mm:ss.cc */
    static String clock(double seconds) {
        long centis = Math.round(seconds * 100);
        return String.format(Locale.ROOT, "%d:%02d:%02d.%02d",
                centis / 360000, centis / 6000 % 60, centis / 100 % 60, centis % 100);
    }
}
