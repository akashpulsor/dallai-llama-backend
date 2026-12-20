package com.dalai.llama.postprod.domain;

/**
 * Where on the picture a caption sits, chosen per line; null keeps where its look puts it (mostly
 * low centre). {@code numpad} is the ASS alignment: 1-3 bottom, 4-6 middle, 7-9 top, each left,
 * centre, right.
 */
public enum CaptionPosition {
    BOTTOM_LEFT(1), BOTTOM(2), BOTTOM_RIGHT(3),
    MIDDLE_LEFT(4), MIDDLE(5), MIDDLE_RIGHT(6),
    TOP_LEFT(7), TOP(8), TOP_RIGHT(9);

    private final int numpad;

    CaptionPosition(int numpad) {
        this.numpad = numpad;
    }

    public int numpad() {
        return numpad;
    }
}
