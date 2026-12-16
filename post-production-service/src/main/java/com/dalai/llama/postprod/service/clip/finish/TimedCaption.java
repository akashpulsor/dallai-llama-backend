package com.dalai.llama.postprod.service.clip.finish;

/** A caption line placed on the finished film's clock. */
public record TimedCaption(String text, double startSeconds, double endSeconds) {

    public double seconds() {
        return endSeconds - startSeconds;
    }
}
