package com.dalai.llama.postprod.service.clip.finish;

import java.util.UUID;

/** One shot as it went into the join: which shot, its place in the script and how long it runs. */
public record JoinedShot(UUID shotId, Integer shotNumber, double seconds) {

    public JoinedShot(Integer shotNumber, double seconds) {
        this(null, shotNumber, seconds);
    }
}
