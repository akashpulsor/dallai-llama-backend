package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;

import java.util.Locale;

/**
 * Everything a look decides about its lettering: one {@code [V4+ Styles]} line, less the name and
 * the face, which the script writer supplies.
 *
 * <p>Colours are ASS {@code &HAABBGGRR}: alpha first (00 opaque), then blue, green, red. With
 * {@code borderStyle} 3 the outline colour fills a box behind the words and {@code outline} is its
 * padding.
 *
 * @param alignment numpad position: 2 bottom centre, 1 bottom left, 5 middle centre
 */
public record AssStyle(int fontSize, String primary, String secondary, String outlineColour, String back,
                       int borderStyle, double outline, double shadow, int alignment, int marginH, int marginV) {

    static final String FORMAT = "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, "
            + "BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, "
            + "Shadow, Alignment, MarginL, MarginR, MarginV, Encoding";

    public String line(String name, CaptionFont font) {
        return String.format(Locale.ROOT, "Style: %s,%s,%d,%s,%s,%s,%s,%d,0,0,0,100,100,0,0,%d,%.1f,%.1f,%d,%d,%d,%d,1",
                name, font.family(), fontSize, primary, secondary, outlineColour, back, font.bold() ? -1 : 0,
                borderStyle, outline, shadow, alignment, marginH, marginH, marginV);
    }
}
