package com.dalai.llama.postprod.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * The languages a film can be dubbed into. {@code voiced}: our voices (ElevenLabs eleven_v3) can
 * speak translated lines in it; the others can still be dubbed with the creator's own recording,
 * since lip-sync follows the sound of the voice, not the words.
 */
public enum DubLanguage {
    ENGLISH("en", "English", true),
    HINDI("hi", "Hindi", true),
    BENGALI("bn", "Bengali", true),
    TAMIL("ta", "Tamil", true),
    TELUGU("te", "Telugu", true),
    MARATHI("mr", "Marathi", true),
    PUNJABI("pa", "Punjabi", true),
    URDU("ur", "Urdu", true),
    GUJARATI("gu", "Gujarati", false),
    KANNADA("kn", "Kannada", false),
    MALAYALAM("ml", "Malayalam", false),
    ODIA("or", "Odia", false);

    private final String code;
    private final String label;
    private final boolean voiced;

    DubLanguage(String code, String label, boolean voiced) {
        this.code = code;
        this.label = label;
        this.voiced = voiced;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public boolean voiced() {
        return voiced;
    }

    public static Optional<DubLanguage> fromCode(String code) {
        return Arrays.stream(values()).filter(language -> language.code.equalsIgnoreCase(code == null ? "" : code.trim())).findFirst();
    }
}
