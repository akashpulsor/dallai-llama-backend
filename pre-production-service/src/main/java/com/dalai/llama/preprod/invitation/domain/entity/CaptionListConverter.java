package com.dalai.llama.preprod.invitation.domain.entity;

import com.dalai.llama.preprod.invitation.domain.CardCaption;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.ArrayList;
import java.util.List;

/** A card video's captions: a handful, always read whole, never queried; a JSON text column. */
@Converter
public class CaptionListConverter implements AttributeConverter<List<CardCaption>, String> {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<CardCaption>> TYPE = new TypeReference<>() {};

    @Override
    public String convertToDatabaseColumn(List<CardCaption> captions) {
        try {
            return JSON.writeValueAsString(captions == null ? List.of() : captions);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write captions", e);
        }
    }

    @Override
    public List<CardCaption> convertToEntityAttribute(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return new ArrayList<>(JSON.readValue(json, TYPE));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read captions", e);
        }
    }
}
