package com.dalai.llama.postprod.kafka;

import java.util.UUID;

/** A section edit was asked for; the consumer sends it to the video-to-video model. */
public record SectionEditRequestedEvent(UUID editId, String tenantId) {
}
