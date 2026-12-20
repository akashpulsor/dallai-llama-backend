package com.dalai.llama.postprod.service.sound;

import java.util.regex.Pattern;

/**
 * Delivery cues typed into a dialogue line in square brackets -- {@code [whispers]},
 * {@code [laughs]}, {@code [short pause]} -- which ElevenLabs eleven_v3 acts out instead of
 * speaking. The default model would read them aloud, so a line with cues is voiced on eleven_v3,
 * and its caption shows only the words. "..." needs nothing: every model takes it as a breath.
 */
public final class SpokenCues {

    public static final String CUE_MODEL = "eleven_v3";

    private static final Pattern CUE = Pattern.compile("\\[[^\\[\\]]{1,40}]");

    private SpokenCues() {
    }

    public static boolean has(String line) {
        return line != null && CUE.matcher(line).find();
    }

    /** The model a line must be voiced with: eleven_v3 when it carries cues, else null (the default). */
    public static String modelFor(String line) {
        return has(line) ? CUE_MODEL : null;
    }

    /** The words as captioned: cues removed and the spaces around them closed up. */
    public static String caption(String line) {
        if (line == null) return "";
        return CUE.matcher(line).replaceAll(" ").replaceAll("\\s+", " ").replaceAll(" ([,.!?…])", "$1").strip();
    }
}
