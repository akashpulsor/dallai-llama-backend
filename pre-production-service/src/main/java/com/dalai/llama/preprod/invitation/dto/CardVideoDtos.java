package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.CardCaption;
import com.dalai.llama.preprod.invitation.domain.CardVideoStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public final class CardVideoDtos {
    private CardVideoDtos() {}

    /** The studio's video editor: what is set, whether it is paid, and the latest MP4.
     * {@code previewUrl} is the card playing itself, for the editor's phone. */
    public record CardVideoView(List<CardCaption> captions, boolean paid, long pricePaise, CardVideoStatus status,
                                String videoUrl, int rendersLeft, String error, OffsetDateTime finishedAt,
                                String previewUrl, boolean hasMusic) {}

    public record CaptionsRequest(@NotNull @Size(max = 6) List<@Valid CardCaption> captions) {}
}
