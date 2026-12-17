package com.dalai.llama.postprod.domain;

/** What happens at every join between two shots. {@code xfade} is ffmpeg's name for the effect;
 * a straight cut has none because nothing is blended. */
public enum FilmTransition {
    CUT(null),
    CROSSFADE("fade"),
    DISSOLVE("dissolve"),
    DIP_TO_BLACK("fadeblack"),
    DIP_TO_WHITE("fadewhite"),
    SLIDE_LEFT("slideleft"),
    SLIDE_UP("slideup"),
    SMOOTH_LEFT("smoothleft"),
    WIPE("wipeleft"),
    CIRCLE_OPEN("circleopen"),
    ZOOM_IN("zoomin"),
    RADIAL("radial"),
    BLUR("hblur"),
    PIXELATE("pixelize");

    private final String xfade;

    FilmTransition(String xfade) {
        this.xfade = xfade;
    }

    public String xfade() {
        return xfade;
    }

    public boolean blends() {
        return xfade != null;
    }
}
