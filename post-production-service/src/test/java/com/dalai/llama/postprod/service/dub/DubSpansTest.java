package com.dalai.llama.postprod.service.dub;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Which stretches of a film are lip-synced. */
class DubSpansTest {

    @Test
    void speechIsPaddedAndLinesCloseTogetherBecomeOneStretch() {
        List<DubSpans.Span> spans = DubSpans.spoken(List.of(
                new DubSpans.Span(2, 4), new DubSpans.Span(4.5, 6), new DubSpans.Span(10, 12)), 20);
        assertThat(spans).hasSize(2);
        assertThat(spans.get(0).start()).isCloseTo(1.75, within(1e-9));
        assertThat(spans.get(0).end()).isCloseTo(6.25, within(1e-9));
        assertThat(spans.get(1).start()).isCloseTo(9.75, within(1e-9));
    }

    @Test
    void aShortLineIsWidenedInsideTheFilmAndTheWholeFilmIsOneStretch() {
        List<DubSpans.Span> spans = DubSpans.spoken(List.of(new DubSpans.Span(0.1, 0.4)), 10);
        assertThat(spans).hasSize(1);
        assertThat(spans.get(0).start()).isCloseTo(0, within(1e-9));
        assertThat(spans.get(0).seconds()).isCloseTo(DubSpans.MIN_SECONDS, within(1e-9));
        assertThat(DubSpans.spoken(List.of(new DubSpans.Span(9.8, 10.5)), 10).get(0).end()).isEqualTo(10);
        assertThat(DubSpans.whole(8)).containsExactly(new DubSpans.Span(0, 8));
        assertThat(DubSpans.seconds(spans)).isCloseTo(1.5, within(1e-9));
    }
}
