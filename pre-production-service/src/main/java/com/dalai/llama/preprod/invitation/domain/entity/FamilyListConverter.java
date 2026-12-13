package com.dalai.llama.preprod.invitation.domain.entity;

import com.dalai.llama.preprod.invitation.domain.FamilyMember;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.ArrayList;
import java.util.List;

/** Family blocks are small, always read whole and never queried, so they live as a JSON text column. */
@Converter
public class FamilyListConverter implements AttributeConverter<List<FamilyMember>, String> {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<FamilyMember>> TYPE = new TypeReference<>() {};

    @Override
    public String convertToDatabaseColumn(List<FamilyMember> members) {
        try {
            return JSON.writeValueAsString(members == null ? List.of() : members);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write family list", e);
        }
    }

    @Override
    public List<FamilyMember> convertToEntityAttribute(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return new ArrayList<>(JSON.readValue(json, TYPE));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read family list", e);
        }
    }
}
