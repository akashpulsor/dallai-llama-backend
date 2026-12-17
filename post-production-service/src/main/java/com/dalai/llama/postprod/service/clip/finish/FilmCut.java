package com.dalai.llama.postprod.service.clip.finish;

import com.fasterxml.jackson.core.type.TypeReference;

import java.util.List;
import java.util.UUID;

/**
 * One shot's place in a finished film, on the film's own clock (blends already taken out): where an
 * editor draws the cut point, seeks to, and places a caption for the shot.
 */
public record FilmCut(UUID shotId, Integer shotNumber, double startSeconds, double endSeconds) {

    private static final TypeReference<List<FilmCut>> CUTS = new TypeReference<>() { };

    public static String write(List<FilmCut> cuts) {
        return JsonColumn.write(cuts, "Cut points");
    }

    public static List<FilmCut> read(String stored) {
        return JsonColumn.read(stored, CUTS);
    }
}
