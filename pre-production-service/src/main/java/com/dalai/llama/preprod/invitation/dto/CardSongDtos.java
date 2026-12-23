package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.CardSongStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class CardSongDtos {
    private CardSongDtos() {}

    /** The song's style in their words, e.g. "Soft shehnai and sitar, joyful and warm". */
    public record CardSongRequest(@NotBlank @Size(max = 400) String prompt) {}

    /** included: the card's plan comes with AI songs. The song, once made, is the card's music. */
    public record CardSongView(boolean included, CardSongStatus status, String prompt, int songsLeft, String error) {}
}
