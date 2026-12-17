package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

/**
 * The Reels "highlight" captions: three bold words at a time, the word being said sitting on a
 * coloured marker -- a thick violet outline around its letters -- rather than turning yellow.
 */
@Component
public class HighlightCaptionLook extends ReelCaptionLook {

    private static final String MARKED = "{\\3c&HE0368B&\\bord16\\shad0}";
    private static final String UNMARKED = "{\\3c&H000000&\\bord6\\shad3}";

    @Override
    public CaptionStyle style() {
        return CaptionStyle.HIGHLIGHT;
    }

    @Override
    String highlight() {
        return MARKED;
    }

    @Override
    String normal() {
        return UNMARKED;
    }
}
