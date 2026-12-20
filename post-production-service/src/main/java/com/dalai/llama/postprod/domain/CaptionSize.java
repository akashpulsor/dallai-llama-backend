package com.dalai.llama.postprod.domain;

/** How big a caption is against its look's own size, chosen per line; null is the look's own. */
public enum CaptionSize {
    SMALL(0.75), LARGE(1.3), XL(1.6);

    private final double scale;

    CaptionSize(double scale) {
        this.scale = scale;
    }

    public double scale() {
        return scale;
    }
}
