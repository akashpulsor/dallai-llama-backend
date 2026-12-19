package com.dalai.llama.postprod.dto;

import com.dalai.llama.postprod.domain.entity.SectionEdit;

import java.math.BigDecimal;
import java.util.UUID;

/** Where a section edit has got to; {@code videoUrl} is the edited section once COMPLETED. */
public record SectionEditView(UUID editId, String status, String model, String videoUrl,
                              BigDecimal durationSeconds, String error) {

    public static SectionEditView of(SectionEdit edit, String videoUrl) {
        return new SectionEditView(edit.getEditId(), edit.getStatus().name(), edit.getModel(), videoUrl,
                edit.getDurationSeconds(), edit.getLastError());
    }
}
