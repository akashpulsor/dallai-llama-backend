package com.dalai.llama.postprod.service.dub;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Which stretches of a film are lip-synced. Speech is padded a little either side (mouths open
 * before the sound starts), stretches close together become one (one call, no visible seam between
 * them), and a very short one is widened so the model has a face to work on. Pure.
 */
public final class DubSpans {

    static final double PAD_SECONDS = 0.25;
    static final double MERGE_GAP_SECONDS = 0.8;
    static final double MIN_SECONDS = 1.5;

    private DubSpans() {
    }

    public record Span(double start, double end) {
        public double seconds() {
            return end - start;
        }
    }

    /** The whole film as one span. */
    public static List<Span> whole(double filmSeconds) {
        return filmSeconds > 0 ? List.of(new Span(0, filmSeconds)) : List.of();
    }

    /** The spans to lip-sync for this speech, inside the film. */
    public static List<Span> spoken(List<Span> speech, double filmSeconds) {
        List<Span> sorted = speech.stream()
                .filter(span -> span.end() > span.start())
                .map(span -> new Span(Math.max(0, span.start() - PAD_SECONDS), Math.min(filmSeconds, span.end() + PAD_SECONDS)))
                .filter(span -> span.end() > span.start())
                .sorted(Comparator.comparingDouble(Span::start))
                .toList();
        List<Span> merged = new ArrayList<>();
        for (Span span : sorted) {
            Span last = merged.isEmpty() ? null : merged.get(merged.size() - 1);
            if (last != null && span.start() - last.end() < MERGE_GAP_SECONDS) {
                merged.set(merged.size() - 1, new Span(last.start(), Math.max(last.end(), span.end())));
            } else {
                merged.add(span);
            }
        }
        List<Span> widened = new ArrayList<>();
        for (Span span : merged) {
            widened.add(widen(span, filmSeconds));
        }
        // Widening can make neighbours touch; join those too.
        List<Span> result = new ArrayList<>();
        for (Span span : widened) {
            Span last = result.isEmpty() ? null : result.get(result.size() - 1);
            if (last != null && span.start() <= last.end()) {
                result.set(result.size() - 1, new Span(last.start(), Math.max(last.end(), span.end())));
            } else {
                result.add(span);
            }
        }
        return result;
    }

    private static Span widen(Span span, double filmSeconds) {
        if (span.seconds() >= MIN_SECONDS || filmSeconds <= MIN_SECONDS) {
            return filmSeconds <= MIN_SECONDS ? new Span(0, filmSeconds) : span;
        }
        double middle = (span.start() + span.end()) / 2;
        double start = Math.max(0, middle - MIN_SECONDS / 2);
        double end = Math.min(filmSeconds, start + MIN_SECONDS);
        return new Span(end - MIN_SECONDS, end);
    }

    /** Total seconds sent to lip-sync. */
    public static double seconds(List<Span> spans) {
        return spans.stream().mapToDouble(Span::seconds).sum();
    }
}
