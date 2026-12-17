package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/** The whole run on screen, each word sweeping from white to yellow as it is spoken (ASS {@code \kf}:
 * the secondary colour is the word before it is sung, the primary after). */
@Component
public class KaraokeCaptionLook extends ChunkedCaptionLook {

    @Override
    public CaptionStyle style() {
        return CaptionStyle.KARAOKE;
    }

    @Override
    public CaptionFont defaultFont() {
        return CaptionFont.POPPINS;
    }

    @Override
    public AssStyle assStyle(int width, int height) {
        return new AssStyle(Math.round(Math.min(width, height) * 0.06f), "&H0000D7FF", "&H00FFFFFF", "&H00000000",
                "&H64000000", 1, 4, 2, 2, Math.round(width * 0.07f), Math.round(height * 0.22f));
    }

    @Override
    int wordsPerChunk() {
        return 6;
    }

    @Override
    String runText(List<String> run, double perWord) {
        long centis = Math.max(1, Math.round(perWord * 100));
        return run.stream().map(word -> "{\\kf" + centis + "}" + word).collect(Collectors.joining(" "));
    }
}
