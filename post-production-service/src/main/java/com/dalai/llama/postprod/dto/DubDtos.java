package com.dalai.llama.postprod.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Requests and views for a film's language versions (FilmDubController). */
public final class DubDtos {

    private DubDtos() {
    }

    /** @param voiced our voices can speak translated lines in it; if not, dub with your own voice */
    public record LanguageView(String code, String label, boolean voiced) {
    }

    /**
     * One dialogue line and its translation.
     *
     * @param originalSeconds how long the original takes to say -- the translation should fit it
     * @param stale           the original line changed after it was translated
     * @param voiced          the translation is already spoken (a dub reuses that audio)
     */
    public record TranslationLineView(UUID layerId, Integer shotNumber, String original, BigDecimal originalSeconds,
                                      String translation, BigDecimal translatedSeconds, boolean stale, boolean voiced,
                                      boolean voiceable) {
    }

    public record TranslationsView(String language, List<TranslationLineView> lines) {
    }

    public record TranslateRequest(@NotBlank String language) {
    }

    public record EditTranslationRequest(@NotBlank String language, @NotBlank @Size(max = 1000) String text) {
    }

    /**
     * A language version, being made or made.
     *
     * @param stage    what the worker is doing, while it works
     * @param videoUrl the dubbed film once it is ready
     */
    public record DubView(UUID dubId, String language, String languageLabel, String mode, String scope, String quality,
                          String status, String stage, String videoUrl, BigDecimal durationSeconds,
                          BigDecimal lipsyncSeconds, String notes, String error, OffsetDateTime createdAt,
                          OffsetDateTime completedAt) {
    }

    /** A film the profile can play: the film as made (language null) or one of its dubbed versions. */
    public record FilmVersionView(String language, String label, UUID renderId, String videoUrl) {
    }
}
