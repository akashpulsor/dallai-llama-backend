package com.dalai.llama.postprod.service.clip.finish;

/** One shot as it went into the join: its place in the script and how long it runs. */
public record JoinedShot(Integer shotNumber, double seconds) {
}
