package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.List;

/** The creator's caption lines as they are stored on a film: one JSON array, null when none. */
public final class CaptionLinesCodec {

    private static final TypeReference<List<CaptionLine>> LINES = new TypeReference<>() { };

    private CaptionLinesCodec() {
    }

    public static String write(List<CaptionLine> lines) {
        return JsonColumn.write(lines, "Captions");
    }

    public static List<CaptionLine> read(String stored) {
        return JsonColumn.read(stored, LINES);
    }
}
