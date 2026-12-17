package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

/** Plain film subtitles: small white words with a thin outline at the foot of the frame, a sentence at a time. */
@Component
public class ClassicCaptionLook extends ChunkedCaptionLook {

    @Override
    public CaptionStyle style() {
        return CaptionStyle.CLASSIC;
    }

    @Override
    public CaptionFont defaultFont() {
        return CaptionFont.HIND;
    }

    @Override
    public AssStyle assStyle(int width, int height) {
        return new AssStyle(Math.round(Math.min(width, height) * 0.05f), "&H00FFFFFF", "&H00FFFFFF", "&H00000000",
                "&H80000000", 1, 2, 1, 2, Math.round(width * 0.06f), Math.round(height * 0.06f));
    }

    @Override
    int wordsPerChunk() {
        return 9;
    }
}
