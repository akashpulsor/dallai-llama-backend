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

    /**
     * This style where a line was placed and as big as it was asked: anchored at {@code numpad} with
     * a 6% margin from the edge it sits on (a look's own margin is set for its own place -- Elegant
     * lifts 20% off the bottom, which would push a top caption far down), and the face scaled by
     * {@code scale}, its words in {@code colour} (#RRGGBB). Nulls keep the look's own.
     */
    public AssStyle placed(Integer numpad, Double scale, String colour, int height) {
        if (numpad == null && scale == null && colour == null) return this;
        int align = numpad == null ? alignment : numpad;
        int edge = numpad == null ? marginV : Math.round(height * 0.06f);
        int size = scale == null ? fontSize : (int) Math.round(fontSize * scale);
        String words = colour == null ? primary : assColour(colour);
        return new AssStyle(size, words, secondary, outlineColour, back, borderStyle, outline, shadow, align, marginH, edge);
    }

    /** #RRGGBB as ASS's opaque &H00BBGGRR. */
    static String assColour(String hex) {
        String rgb = hex.substring(1).toUpperCase(Locale.ROOT);
        return "&H00" + rgb.substring(4, 6) + rgb.substring(2, 4) + rgb.substring(0, 2);
    }

    public String line(String name, CaptionFont font) {
        return String.format(Locale.ROOT, "Style: %s,%s,%d,%s,%s,%s,%s,%d,0,0,0,100,100,0,0,%d,%.1f,%.1f,%d,%d,%d,%d,1",
                name, font.family(), fontSize, primary, secondary, outlineColour, back, font.bold() ? -1 : 0,
                borderStyle, outline, shadow, alignment, marginH, marginH, marginV);
    }
}
