package com.dalai.llama.postprod.domain;

/**
 * The lettering captions are set in. Every face is installed in the image (Dockerfile,
 * post-production-service/fonts, all SIL OFL), so libass finds it by {@link #family()}.
 *
 * <p>Script faces are never set in capitals -- joined handwriting in capitals is unreadable -- and a
 * line written in Devanagari is moved to a face that has it, so Hindi never renders as boxes.
 */
public enum CaptionFont {
    POPPINS("Poppins", true, false, false),
    ANTON("Anton", false, false, false),
    BEBAS_NEUE("Bebas Neue", false, false, false),
    CINZEL_DECORATIVE("Cinzel Decorative", true, false, false),
    GREAT_VIBES("Great Vibes", false, true, false),
    PARISIENNE("Parisienne", false, true, false),
    PACIFICO("Pacifico", false, true, false),
    HIND("Hind", true, false, true),
    KALAM("Kalam", true, true, true),
    TIRO_DEVANAGARI("Tiro Devanagari Hindi", false, false, true),
    ROZHA_ONE("Rozha One", false, false, true),
    YATRA_ONE("Yatra One", false, false, true);

    private final String family;
    private final boolean bold;
    private final boolean script;
    private final boolean devanagari;

    CaptionFont(String family, boolean bold, boolean script, boolean devanagari) {
        this.family = family;
        this.bold = bold;
        this.script = script;
        this.devanagari = devanagari;
    }

    /** The family name fontconfig knows the installed file by. */
    public String family() {
        return family;
    }

    /** The installed file is the bold cut, so the style must ask for bold to match it. */
    public boolean bold() {
        return bold;
    }

    /** Joined handwriting: keep the creator's own case. */
    public boolean script() {
        return script;
    }

    /** This face, or the nearest one that can draw {@code text}: a Devanagari line in a Latin-only
     * face goes to Kalam if the face was handwriting, otherwise to Hind. */
    public CaptionFont forText(String text) {
        if (devanagari || text == null || text.codePoints().noneMatch(CaptionFont::isDevanagari)) {
            return this;
        }
        return script ? KALAM : HIND;
    }

    static boolean isDevanagari(int codePoint) {
        return Character.UnicodeBlock.of(codePoint) == Character.UnicodeBlock.DEVANAGARI;
    }
}
