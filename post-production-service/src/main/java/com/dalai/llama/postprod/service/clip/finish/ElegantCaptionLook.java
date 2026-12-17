package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

/** Soft gold calligraphy that fades in and out, for weddings and invitations. Script faces have a
 * small body, so it is set larger than the other looks. */
@Component
public class ElegantCaptionLook extends ChunkedCaptionLook {

    @Override
    public CaptionStyle style() {
        return CaptionStyle.ELEGANT;
    }

    @Override
    public CaptionFont defaultFont() {
        return CaptionFont.GREAT_VIBES;
    }

    @Override
    public AssStyle assStyle(int width, int height) {
        // Pale gold #FFE6A0, written blue-green-red. Script strokes are thin, so the edge is fine and
        // half see-through and the lift off a bright sky comes from a soft shadow instead.
        return new AssStyle(Math.round(Math.min(width, height) * 0.12f), "&H00A0E6FF", "&H00A0E6FF", "&H80203040",
                "&H78000000", 1, 0.8, 3, 2, Math.round(width * 0.07f), Math.round(height * 0.2f));
    }

    @Override
    int wordsPerChunk() {
        return 5;
    }

    @Override
    String tags() {
        return "{\\fad(400,300)}";
    }

    @Override
    String lettering() {
        return "{\\blur0.8}";
    }
}
