package com.dalai.llama.postprod.dto;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.SoundLayerKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Generate a sound for a shot: a cue or effect from a description ("a single temple bell, long
 * ring"), or a dialogue line from the words to say.
 *
 * @param prompt          the description, or for DIALOGUE the words spoken (and captioned)
 * @param durationSeconds how long to make it (music only; an effect or a line is as long as it is)
 * @param offsetMs        where it starts, from the start of the shot
 * @param voiceId         DIALOGUE only, required: the voice that speaks it (a built-in voice's provider id)
 * @param emotion         DIALOGUE only: how it is delivered -- "joyful", "tender", "excited"...
 * @param captioned       DIALOGUE only: burn the words in while they are spoken; null = yes
 * @param captionStyle    the caption's own look; null = the film's
 * @param captionFont     the caption's own face; null = the film's */
public record GenerateSoundLayerRequest(@NotNull UUID shotId, @NotNull SoundLayerKind kind,
                                        @NotBlank @Size(max = 600) String prompt,
                                        @Min(1) @Max(120) Integer durationSeconds, @PositiveOrZero Integer offsetMs,
                                        @Size(max = 128) String voiceId, @Size(max = 32) String emotion,
                                        Boolean captioned, CaptionStyle captionStyle, CaptionFont captionFont) {

    public GenerateSoundLayerRequest(UUID shotId, SoundLayerKind kind, String prompt, Integer durationSeconds,
                                     Integer offsetMs) {
        this(shotId, kind, prompt, durationSeconds, offsetMs, null, null, null, null, null);
    }
}
