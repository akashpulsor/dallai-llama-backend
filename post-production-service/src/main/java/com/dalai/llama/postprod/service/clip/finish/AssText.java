package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The text side of an ASS script, shared by every look: words, chunks, timing and the clock. */
final class AssText {

    private AssText() {
    }

    /** The creator's words with the characters ASS treats as markup taken out; in capitals when
     * the look wants them and the face is not handwriting. */
    static List<String> words(String text, boolean capitals, CaptionFont font) {
        String clean = text.replace('{', ' ').replace('}', ' ').replace('\\', ' ').strip();
        if (capitals && !font.script()) {
            clean = clean.toUpperCase(Locale.ROOT);
        }
        return clean.isEmpty() ? List.of() : List.of(clean.split("\\s+"));
    }

    /** Runs of at most {@code size} words, in order. */
    static List<List<String>> chunks(List<String> words, int size) {
        List<List<String>> chunks = new ArrayList<>();
        for (int start = 0; start < words.size(); start += size) {
            chunks.add(words.subList(start, Math.min(words.size(), start + size)));
        }
        return chunks;
    }

    /** Each word's share of the caption: a written line has no word timing, and for a spoken one an
     * even share is close enough at a few words a chunk. */
    static double perWord(TimedCaption caption, int words) {
        return words == 0 ? 0 : caption.seconds() / words;
    }

    static String event(String style, double start, double end, String text) {
        return "Dialogue: 0," + clock(start) + ',' + clock(end) + ',' + style + ",,0,0,0,," + text + '\n';
    }

    /** ASS clock: h:mm:ss.cc */
    static String clock(double seconds) {
        long centis = Math.round(seconds * 100);
        return String.format(Locale.ROOT, "%d:%02d:%02d.%02d",
                centis / 360000, centis / 6000 % 60, centis / 100 % 60, centis % 100);
    }
}
