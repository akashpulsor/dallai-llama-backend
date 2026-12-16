package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionStyle;

import java.util.List;

/** Turns placed caption lines into a subtitle script ffmpeg can burn in, in one look. */
public interface CaptionRenderer {

    CaptionStyle style();

    /** An ASS script for a {@code width}x{@code height} film. */
    String render(List<TimedCaption> captions, int width, int height);
}
