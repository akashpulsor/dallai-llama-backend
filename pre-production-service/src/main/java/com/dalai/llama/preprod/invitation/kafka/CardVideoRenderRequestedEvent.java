package com.dalai.llama.preprod.invitation.kafka;

import com.dalai.llama.preprod.invitation.domain.CardCaption;

import java.util.List;
import java.util.UUID;

/** For post-production: record {@code pageUrl}, lay the captions and the song over it, and write
 * the MP4 to {@code bucket}/{@code objectKey}. post-production's CardVideoRenderRequestedEvent is
 * the same shape; change both together. */
public record CardVideoRenderRequestedEvent(UUID renderId, UUID invitationId, String pageUrl, String musicUrl,
                                            List<CardCaption> captions, String bucket, String objectKey) {
}
