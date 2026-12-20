package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionMotion;

import java.util.Locale;

/**
 * The ASS override tags that bring a run of caption words on screen for a {@link CaptionMotion}.
 * Movements that travel are drawn from where the look's style anchors its words, so a slide ends
 * exactly where the words would have sat; the rest scale, fade or rotate in place.
 *
 * <p>Empty for {@link CaptionMotion#LOOK}: the look then uses its own entrance.
 */
final class CaptionEntry {

    private CaptionEntry() {
    }

    static String tags(CaptionMotion motion, AssStyle style, int width, int height) {
        if (motion == null || motion == CaptionMotion.LOOK) {
            return "";
        }
        int x = anchorX(style, width);
        int y = anchorY(style, height);
        int lift = Math.round(height * 0.035f);
        return switch (motion) {
            case LOOK, NONE -> "{}";
            case FADE -> "{\\fad(220,120)}";
            case POP -> "{\\fscx60\\fscy60\\t(0,120,\\fscx112\\fscy112)\\t(120,200,\\fscx100\\fscy100)}";
            case SLIDE_UP -> move(x, y + lift, x, y, 200) + "{\\fad(120,0)}";
            case SLIDE_LEFT -> move(x + Math.round(width * 0.18f), y, x, y, 220) + "{\\fad(100,0)}";
            case DROP -> move(x, y - lift * 2, x, y, 240) + "{\\fad(80,0)}";
            case ZOOM_IN -> "{\\fscx160\\fscy160\\alpha&HFF&\\t(0,220,\\fscx100\\fscy100\\alpha&H00&)}";
            case BOUNCE -> move(x, y + lift, x, y - lift / 3, 130)
                    + "{\\fscy80\\t(0,130,\\fscy108)\\t(130,240,\\fscy100)}";
            case SHAKE -> "{\\frz-5\\t(0,70,\\frz4)\\t(70,140,\\frz-3)\\t(140,210,\\frz1)\\t(210,260,\\frz0)}";
        };
    }

    /** Where the style puts the words' anchor line: bottom, middle or top by its numpad alignment. */
    private static int anchorY(AssStyle style, int height) {
        int row = (style.alignment() - 1) / 3; // 0 bottom, 1 middle, 2 top
        return switch (row) {
            case 0 -> height - style.marginV();
            case 1 -> height / 2;
            default -> style.marginV();
        };
    }

    /** Where the style puts the words across: left, centre or right by its numpad alignment. */
    private static int anchorX(AssStyle style, int width) {
        return switch ((style.alignment() - 1) % 3) { // 0 left, 1 centre, 2 right
            case 0 -> style.marginH();
            case 2 -> width - style.marginH();
            default -> width / 2;
        };
    }

    private static String move(int x1, int y1, int x2, int y2, int millis) {
        return String.format(Locale.ROOT, "{\\move(%d,%d,%d,%d,0,%d)}", x1, y1, x2, y2, millis);
    }
}
