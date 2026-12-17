package com.dalai.llama.postprod.service.clip.finish;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;

/** A list kept in one text column as a JSON array: null when empty, and empty rather than failing
 * when unreadable -- a film's details are never worth losing the film over. */
final class JsonColumn {

    private static final ObjectMapper JSON = new ObjectMapper();

    private JsonColumn() {
    }

    static String write(List<?> items, String what) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(items);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException(what + " could not be stored", ex);
        }
    }

    static <T> List<T> read(String stored, TypeReference<List<T>> type) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(stored, type);
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}
