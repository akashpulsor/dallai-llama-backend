package com.dalai.llama.postprod.kafka;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.UUID;

/** From pre-production (invitations): record {@code pageUrl} -- the couple's card playing itself --
 * lay the captions and the card's song over it, and write the MP4 to {@code bucket}/{@code objectKey}.
 * Same shape as pre-production's event of this name; change both together. */
public record CardVideoRenderRequestedEvent(UUID renderId, UUID invitationId, String pageUrl, String musicUrl,
                                            List<Caption> captions, String bucket, String objectKey) {

    /** Shown from {@code at} seconds for {@code seconds} ("for" in JSON). */
    public record Caption(String text, double at, @JsonProperty("for") double seconds) {}
}
