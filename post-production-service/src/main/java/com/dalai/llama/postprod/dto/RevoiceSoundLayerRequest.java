package com.dalai.llama.postprod.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Say a dialogue line again in another voice -- a cast member's or a built-in one. */
public record RevoiceSoundLayerRequest(@NotBlank @Size(max = 128) String voiceId) {
}
