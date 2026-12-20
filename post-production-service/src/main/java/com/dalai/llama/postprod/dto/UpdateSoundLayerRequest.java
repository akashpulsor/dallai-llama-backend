package com.dalai.llama.postprod.dto;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;

/** Moves, levels or switches a sound layer, or changes a dialogue line's caption. PATCH: only the
 * fields sent change. A caption's look and face cannot be cleared back to the film's here; choose
 * the film's own instead. */
public record UpdateSoundLayerRequest(@PositiveOrZero Integer offsetMs,
                                      @DecimalMin("-60") @DecimalMax("12") BigDecimal volumeDb,
                                      @PositiveOrZero Integer fadeInMs,
                                      @PositiveOrZero Integer fadeOutMs,
                                      Boolean included,
                                      Boolean captioned,
                                      CaptionStyle captionStyle,
                                      CaptionFont captionFont,
                                      @jakarta.validation.Valid CaptionPlacement captionPlacement) {

    public UpdateSoundLayerRequest(Integer offsetMs, BigDecimal volumeDb, Integer fadeInMs, Integer fadeOutMs,
                                   Boolean included) {
        this(offsetMs, volumeDb, fadeInMs, fadeOutMs, included, null, null, null, null);
    }

    public UpdateSoundLayerRequest(Integer offsetMs, BigDecimal volumeDb, Integer fadeInMs, Integer fadeOutMs,
                                   Boolean included, Boolean captioned, CaptionStyle captionStyle, CaptionFont captionFont) {
        this(offsetMs, volumeDb, fadeInMs, fadeOutMs, included, captioned, captionStyle, captionFont, null);
    }
}
