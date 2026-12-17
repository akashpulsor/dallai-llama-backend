package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

/**
 * Neon: white letters inside a glowing pink outline, four words at a time. The glow is the outline
 * blurred -- with an outline, ASS blurs only the outline, so the letters stay sharp.
 */
@Component
public class NeonCaptionLook extends ChunkedCaptionLook {

    @Override
    public CaptionStyle style() {
        return CaptionStyle.NEON;
    }

    @Override
    public CaptionFont defaultFont() {
        return CaptionFont.BEBAS_NEUE;
    }

    @Override
    public AssStyle assStyle(int width, int height) {
        int size = Math.round(Math.min(width, height) * 0.08f);
        // Outline &H00B469FF: hot pink (BGR), opaque.
        return new AssStyle(size, "&H00FFFFFF", "&H00FFFFFF", "&H00B469FF", "&H00000000",
                1, Math.max(3, size * 0.09), 0, 2, Math.round(width * 0.07f), Math.round(height * 0.24f));
    }

    @Override
    int wordsPerChunk() {
        return 4;
    }

    @Override
    boolean capitals() {
        return true;
    }

    @Override
    String tags() {
        return "{\\fad(120,80)}";
    }

    @Override
    String lettering() {
        return "{\\blur6}";
    }
}
