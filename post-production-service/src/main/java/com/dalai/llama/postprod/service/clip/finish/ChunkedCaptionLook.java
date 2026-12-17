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

    /** Override tags put in front of every run, e.g. a fade. */
    String tags() {
        return "";
    }

    /** One run as written into the script; {@code perWord} is each word's seconds. */
    String runText(List<String> run, double perWord) {
        return String.join(" ", run);
    }

    @Override
    public void appendEvents(StringBuilder ass, TimedCaption caption, CaptionFont font, String styleName) {
        List<String> words = AssText.words(caption.text(), capitals(), font);
        double perWord = AssText.perWord(caption, words.size());
        double start = caption.startSeconds();
        for (List<String> run : AssText.chunks(words, wordsPerChunk())) {
            double end = start + run.size() * perWord;
            ass.append(AssText.event(styleName, start, end, tags() + runText(run, perWord)));
            start = end;
        }
    }
}
