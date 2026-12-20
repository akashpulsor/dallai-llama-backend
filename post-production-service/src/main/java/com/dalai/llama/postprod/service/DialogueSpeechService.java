package com.dalai.llama.postprod.service;

import java.util.UUID;

/** "Say these words in this voice, like this": a dialogue line typed on the film's timeline. Unlike
 * {@link VoiceSynthesisService} there is no sample to clone -- the voice is a ready provider voice. */
public interface DialogueSpeechService {

    /** @param emotion how the line is delivered ("joyful", "tender"...); null for a natural read */
    AudioGenerationResult speak(UUID tenantId, UUID projectId, String idempotencyKey, String voiceId, String text,
                                String emotion);

    /** @param ttsModel the ElevenLabs model to speak with ("eleven_v3" for Bengali, Telugu, Marathi...);
     *                  null for the gateway's default */
    AudioGenerationResult speak(UUID tenantId, UUID projectId, String idempotencyKey, String voiceId, String text,
                                String emotion, String ttsModel);
}
