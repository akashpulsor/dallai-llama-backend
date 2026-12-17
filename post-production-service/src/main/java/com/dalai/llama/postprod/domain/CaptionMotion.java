package com.dalai.llama.postprod.domain;

/**
 * How each run of caption words enters the frame -- the Reels text animations. Independent of the
 * look ({@link CaptionStyle}), so any look can slide, pop or drop in. {@code LOOK} keeps the
 * look's own entrance (a short fade for most, the gold fade for Elegant).
 */
public enum CaptionMotion {
    LOOK,
    NONE,
    FADE,
    POP,
    SLIDE_UP,
    SLIDE_LEFT,
    DROP,
    ZOOM_IN,
    BOUNCE,
    SHAKE
}
