package com.dalai.llama.postprod.domain;

/** The lip-sync models a dub can use (fal, through llm-gateway), with their price per second of
 * video for the creator's estimate. Both follow the audio, so any spoken language works. */
public enum LipSyncModel {
    STANDARD("fal-ai/sync-lipsync/v2", 0.05),
    PRO("fal-ai/sync-lipsync/v2/pro", 0.0833);

    private final String modelId;
    private final double usdPerSecond;

    LipSyncModel(String modelId, double usdPerSecond) {
        this.modelId = modelId;
        this.usdPerSecond = usdPerSecond;
    }

    public String modelId() {
        return modelId;
    }

    public double usdPerSecond() {
        return usdPerSecond;
    }
}
