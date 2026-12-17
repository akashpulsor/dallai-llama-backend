package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

/** White words on a dark box behind them, the TikTok look: readable over any picture, however busy. */
@Component
public class BoxedCaptionLook extends ChunkedCaptionLook {

    @Override
    public CaptionStyle style() {
        return CaptionStyle.BOXED;
    }

    @Override
    public CaptionFont defaultFont() {
        return CaptionFont.POPPINS;
    }

    @Override
    public AssStyle assStyle(int width, int height) {
        int size = Math.round(Math.min(width, height) * 0.055f);
        // Border style 3: the outline colour (25% see-through black) fills a box, padded by "outline".
        return new AssStyle(size, "&H00FFFFFF", "&H00FFFFFF", "&H40000000", "&H00000000",
                3, Math.max(4, size * 0.22), 0, 2, Math.round(width * 0.08f), Math.round(height * 0.22f));
    }

    @Override
    int wordsPerChunk() {
        return 5;
    }

    @Override
    String tags() {
        return "{\\fad(60,0)}";
    }
}
