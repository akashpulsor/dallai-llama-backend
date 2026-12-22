package com.dalai.llama.preprod.invitation.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A line of text burnt into the card's video: shown from {@code at} seconds for {@code seconds}.
 * JSON calls the length "for", as the studio's editor does. */
public record CardCaption(
        @NotBlank @Size(max = 70) String text,
        @DecimalMin("0") @DecimalMax("60") double at,
        @JsonProperty("for") @DecimalMin("1") @DecimalMax("10") double seconds) {
}
