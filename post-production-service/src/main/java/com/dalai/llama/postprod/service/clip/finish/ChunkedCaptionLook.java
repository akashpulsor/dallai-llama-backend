package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;

import java.util.List;

/** A look that shows a line a few words at a time, each run on screen for its words' share of the
 * line. Subclasses say how many words, whether in capitals, and how a run is written. */
abstract class ChunkedCaptionLook implements CaptionLook {

    abstract int wordsPerChunk();

    boolean capitals() {
        return false;
    }

    /** The look's own entrance, put in front of every run unless a motion was chosen, e.g. a fade. */
    String tags() {
        return "";
    }

    /** Tags the lettering always carries, whatever the entrance, e.g. a soft edge. */
    String lettering() {
        return "";
    }

    /** One run as written into the script; {@code perWord} is each word's seconds. */
    String runText(List<String> run, double perWord) {
        return String.join(" ", run);
    }

    @Override
    public void appendEvents(StringBuilder ass, TimedCaption caption, CaptionFont font, String styleName, String entry) {
        String enter = (entry.isEmpty() ? tags() : entry) + lettering();
        List<String> words = AssText.words(caption.text(), capitals(), font);
        double perWord = AssText.perWord(caption, words.size());
        double start = caption.startSeconds();
        for (List<String> run : AssText.chunks(words, wordsPerChunk())) {
            double end = start + run.size() * perWord;
            ass.append(AssText.event(styleName, start, end, enter + runText(run, perWord)));
            start = end;
        }
    }
}
