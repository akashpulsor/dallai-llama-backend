package com.dalai.llama.postprod.kafka;

import java.util.UUID;

/** Back to pre-production: the MP4 is at the requested key, or {@code error} says why not (shown to
 * the couple, so plain words). */
public record CardVideoRenderCompletedEvent(UUID renderId, UUID invitationId, boolean ok, String error, double seconds) {

    public static CardVideoRenderCompletedEvent done(CardVideoRenderRequestedEvent e, double seconds) {
        return new CardVideoRenderCompletedEvent(e.renderId(), e.invitationId(), true, null, seconds);
    }

    public static CardVideoRenderCompletedEvent failed(CardVideoRenderRequestedEvent e, String error) {
        return new CardVideoRenderCompletedEvent(e.renderId(), e.invitationId(), false, error, 0);
    }
}
