package com.dalai.llama.preprod.invitation.kafka;

import java.util.UUID;

/** From post-production: the render finished, with the MP4 at the requested key, or failed with
 * an {@code error} for the couple. Same shape as post-production's event of this name. */
public record CardVideoRenderCompletedEvent(UUID renderId, UUID invitationId, boolean ok, String error, double seconds) {
}
