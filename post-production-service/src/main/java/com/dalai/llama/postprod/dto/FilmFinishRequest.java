package com.dalai.llama.postprod.dto;

import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.FilmTransition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * How to finish the film being joined. Every field is optional: an empty body joins with straight
 * cuts and no captions, exactly as before.
 *
 * @param captions lines to burn in. A line placed by {@code shotNumber} runs across that shot; one
 *                 placed by seconds runs where it says. A line with neither is ignored.
 */
public record FilmFinishRequest(
        FilmTransition transition,
        @DecimalMin("0.2") @DecimalMax("1.5") Double transitionSeconds,
        CaptionStyle captionStyle,
        @Valid @Size(max = 200) List<CaptionLine> captions
) {

    public record CaptionLine(
            @NotBlank @Size(max = 120) String text,
            Integer shotNumber,
            @DecimalMin("0") Double startSeconds,
            @DecimalMin("0") Double endSeconds
    ) {
    }
}
