package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;

/**
 * One caption look: how its lettering is styled and how a line moves on screen. The face is chosen
 * separately, so every look works in every {@link CaptionFont}; {@link CaptionScriptWriter}
 * combines looks, so one film can carry several.
 */
public interface CaptionLook {

    CaptionStyle style();

    /** The face used when neither the line nor the film chose one. */
    CaptionFont defaultFont();

    /** The style line for a {@code width}x{@code height} film. */
    AssStyle assStyle(int width, int height);

    /** Appends this caption's events, set in {@code font}, under the style named {@code styleName}. */
    void appendEvents(StringBuilder ass, TimedCaption caption, CaptionFont font, String styleName);
}
