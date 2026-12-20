package com.dalai.llama.postprod.kafka;

import java.util.UUID;

/** A language version to make. Keyed by tenant. */
public record FilmDubRequestedEvent(UUID dubId, String tenantId) {
}
