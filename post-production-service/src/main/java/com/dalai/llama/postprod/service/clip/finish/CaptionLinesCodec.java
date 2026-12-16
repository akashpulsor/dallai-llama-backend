package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;

/** The creator's caption lines as they are stored on a film: one JSON array, null when none. */
public final class CaptionLinesCodec {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<CaptionLine>> LINES = new TypeReference<>() { };

    private CaptionLinesCodec() {
    }

    public static String write(List<CaptionLine> lines) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(lines);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Captions could not be stored", ex);
        }
    }

    /** Empty rather than failing: a film's captions are never worth losing the film over. */
    public static List<CaptionLine> read(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(stored, LINES);
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}
