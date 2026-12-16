package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionStyle;
import com.dalai.llama.postprod.domain.FilmTransition;
import com.dalai.llama.postprod.domain.entity.FilmRender;
import com.dalai.llama.postprod.dto.FilmFinishRequest;
import com.dalai.llama.postprod.dto.FilmFinishRequest.CaptionLine;

import java.math.BigDecimal;
import java.util.List;

/**
 * How one film is finished: the transition at its joins and its captions.
 *
 * <p>Read from the request when the film is asked for and stored on the row, then read back from
 * the row by the worker -- so the queue event stays an id and nothing else.
 */
public record FilmFinish(FilmTransition transition, double transitionSeconds,
                         CaptionStyle captionStyle, List<CaptionLine> captions) {

    public static final double DEFAULT_TRANSITION_SECONDS = 0.4;

    public static final FilmFinish PLAIN = new FilmFinish(FilmTransition.CUT, 0, CaptionStyle.NONE, List.of());

    public static FilmFinish of(FilmFinishRequest request) {
        if (request == null) {
            return PLAIN;
        }
        FilmTransition transition = request.transition() == null ? FilmTransition.CUT : request.transition();
        double seconds = request.transitionSeconds() == null ? DEFAULT_TRANSITION_SECONDS : request.transitionSeconds();
        CaptionStyle style = request.captionStyle() == null ? CaptionStyle.NONE : request.captionStyle();
        List<CaptionLine> lines = request.captions() == null ? List.of() : List.copyOf(request.captions());
        return new FilmFinish(transition, transition.blends() ? seconds : 0, style, lines);
    }

    public static FilmFinish of(FilmRender render) {
        FilmTransition transition = render.getTransition() == null ? FilmTransition.CUT : render.getTransition();
        double seconds = render.getTransitionSeconds() == null ? 0 : render.getTransitionSeconds().doubleValue();
        CaptionStyle style = render.getCaptionStyle() == null ? CaptionStyle.NONE : render.getCaptionStyle();
        return new FilmFinish(transition, seconds, style, CaptionLinesCodec.read(render.getCaptions()));
    }

    /** Writes this onto a film that has not been joined yet. A plain finish leaves every column null. */
    public void applyTo(FilmRender render) {
        render.setTransition(transition.blends() ? transition : null);
        render.setTransitionSeconds(transition.blends() ? BigDecimal.valueOf(transitionSeconds) : null);
        boolean captioned = hasCaptions();
        render.setCaptionStyle(captioned ? captionStyle : null);
        render.setCaptions(captioned ? CaptionLinesCodec.write(captions) : null);
    }

    public boolean hasCaptions() {
        return captionStyle != CaptionStyle.NONE && !captions.isEmpty();
    }

    /** Nothing to do after the join: the joined film is the finished film. */
    public boolean isPlain() {
        return !transition.blends() && !hasCaptions();
    }
}
