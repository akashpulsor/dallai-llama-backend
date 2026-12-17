package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;

/** A caption line placed on the finished film's clock. {@code style} and {@code font} are the
 * line's own choice; null means the film's. */
public record TimedCaption(String text, double startSeconds, double endSeconds, CaptionStyle style, CaptionFont font) {

    public TimedCaption(String text, double startSeconds, double endSeconds) {
        this(text, startSeconds, endSeconds, null, null);
    }

    public double seconds() {
        return endSeconds - startSeconds;
    }
}
