package com.dalai.llama.postprod.service.sound;

import java.util.regex.Pattern;

/**
 * Delivery cues typed into a dialogue line in square brackets -- {@code [whispers]},
 * {@code [laughs]}, {@code [short pause]} -- which ElevenLabs eleven_v3 acts out instead of
 * speaking; its caption shows only the words. "..." is a breath.
 *
 * <p>Every dialogue line is voiced on eleven_v3, as dubs are: it acts the cues, and it keeps an
 * Indian voice's own accent in English, where eleven_multilingual_v2 drifts to an American one.
 */
public final class SpokenCues {

    public static final String MODEL = "eleven_v3";

    private static final Pattern CUE = Pattern.compile("\\[[^\\[\\]]{1,40}]");

    private SpokenCues() {
    }

    /** The words as captioned: cues removed and the spaces around them closed up. */
    public static String caption(String line) {
        if (line == null) return "";
        return CUE.matcher(line).replaceAll(" ").replaceAll("\\s+", " ").replaceAll(" ([,.!?…])", "$1").strip();
    }
}
