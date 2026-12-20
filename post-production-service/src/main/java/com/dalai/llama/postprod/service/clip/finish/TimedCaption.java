package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;

/** A caption line placed on the finished film's clock. {@code style} and {@code font} are the
 * line's own choice, null meaning the film's; {@code position} and {@code size} are where it sits
 * and how big, and {@code colour} (#RRGGBB) its words' colour -- null meaning its look's own. */
public record TimedCaption(String text, double startSeconds, double endSeconds, CaptionStyle style, CaptionFont font,
                           com.dalai.llama.postprod.domain.CaptionPosition position,
                           com.dalai.llama.postprod.domain.CaptionSize size, String colour) {

    public TimedCaption(String text, double startSeconds, double endSeconds, CaptionStyle style, CaptionFont font,
                        com.dalai.llama.postprod.domain.CaptionPosition position,
                        com.dalai.llama.postprod.domain.CaptionSize size) {
        this(text, startSeconds, endSeconds, style, font, position, size, null);
    }

    public TimedCaption(String text, double startSeconds, double endSeconds, CaptionStyle style, CaptionFont font,
                        com.dalai.llama.postprod.domain.CaptionPosition position) {
        this(text, startSeconds, endSeconds, style, font, position, null, null);
    }

    public TimedCaption(String text, double startSeconds, double endSeconds, CaptionStyle style, CaptionFont font) {
        this(text, startSeconds, endSeconds, style, font, null);
    }

    public TimedCaption(String text, double startSeconds, double endSeconds) {
        this(text, startSeconds, endSeconds, null, null);
    }

    public double seconds() {
        return endSeconds - startSeconds;
    }
}
